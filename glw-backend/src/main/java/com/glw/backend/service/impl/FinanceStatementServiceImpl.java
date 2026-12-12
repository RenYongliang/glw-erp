package com.glw.backend.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.glw.backend.finance.BillingCalendar;
import com.glw.backend.finance.FinanceModels;
import com.glw.backend.finance.FinanceModels.Query;
import com.glw.backend.finance.FinanceModels.Page;
import com.glw.backend.finance.FinanceModels.OpenItem;
import com.glw.backend.finance.FinanceModels.Statement;
import com.glw.backend.finance.FinanceModels.Generate;
import com.glw.backend.finance.FinanceModels.StatementDetail;
import com.glw.backend.mapper.FinOpenItemMapper;
import com.glw.backend.mapper.FinStatementMapper;
import com.glw.backend.mapper.FinStatementItemMapper;
import com.glw.backend.mapper.FinAllocationMapper;
import com.glw.backend.mapper.FinProfileMapper;
import com.glw.backend.model.entity.FinStatement;
import com.glw.backend.model.entity.FinStatementTemplate;
import com.glw.backend.service.FinanceOpenItemService;
import com.glw.backend.service.FinanceStatementService;
import com.glw.backend.service.FinanceStatementTemplateService;
import com.glw.backend.service.FinanceAuditService;
import com.glw.backend.service.FinanceLockService;
import com.glw.backend.service.DocumentNumberService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.Locale;
import static com.glw.backend.finance.FinanceSupport.*;

/** Statement lifecycle and immutable statement snapshots. */
@Service
@Profile("!mock")
@RequiredArgsConstructor
public class FinanceStatementServiceImpl extends ServiceImpl<FinStatementMapper, FinStatement>
        implements FinanceStatementService {
    private final FinStatementMapper finStatementMapper;
    private final FinOpenItemMapper finOpenItemMapper;
    private final FinStatementItemMapper finStatementItemMapper;
    private final FinAllocationMapper finAllocationMapper;
    private final FinanceLockService lockService;
    private final FinanceAuditService auditService;
    private final FinanceOpenItemService openItemService;
    private final FinanceStatementTemplateService templateService;
    private final FinProfileMapper profileMapper;
    private final DocumentNumberService numbers;

    private static final List<String> AUTO_DIRECTIONS = List.of("AR", "AP");

    @Transactional
    @Override
    public List<Statement> generate(Generate input) {
        lockService.lock();
        var ids = input.getOpenItemIds().stream().distinct().sorted().toList();
        if (ids.size() != input.getOpenItemIds().size()) throw bad("不可重复选择对账项");
        List<OpenItem> items = ids.stream().map(openItemService::requireOpen).toList();
        OpenItem first = items.getFirst();
        for (OpenItem item : items) {
            if (!Objects.equals(item.getDirection(), first.getDirection()) || !Objects.equals(item.getPartnerId(), first.getPartnerId())
                    || !Objects.equals(item.getCurrency(), first.getCurrency()))
                throw bad("同一对账单只能包含同方向、同往来单位、同币种的记录");
            if (!"OPEN".equals(item.getReconcileStatus())) throw conflict("对账项已被其他对账单使用，请刷新");
            if (item.getBasisReady() == null || item.getBasisReady() == 0)
                throw bad("存在待客户签收的记录，签收后才能生成对账单：" + item.getSourceNo());
        }
        var profile = profileMapper.profile(first.getDirection(), first.getPartnerId());
        // 没有结算档案就没有账单口径（截止日、周期、到期规则），手工出单同样拦住。
        if (profile == null) throw bad("该往来单位尚未建立结算档案，请先到「结算档案」添加后再出单");
        List<Statement> created = new ArrayList<>();
        for (BillingCalendar.Cycle cycle : BillingCalendar.cycles(items, profile)) {
            created.add(createStatement(cycle, input.getRemark(), false, profile));
        }
        return created;
    }

    /**
     * 出一个账单周期对应的对账单：期间、结算月、出单日与到期日都按客户结算档案计算并快照。
     */
    private Statement createStatement(BillingCalendar.Cycle cycle, String remark, boolean auto,
                                      FinanceModels.Profile profile) {
        OpenItem first = cycle.items().getFirst();
        var statement = new Statement();
        statement.setDirection(first.getDirection()); statement.setPartnerId(first.getPartnerId());
        // 往来单位名称统一取最新档案的全称，避免业务单据快照里的简称混进对账单。
        String partnerName = profile.getPartnerName();
        statement.setPartnerName(partnerName == null || partnerName.isBlank()
                ? first.getPartnerName() : partnerName);
        statement.setCurrency(first.getCurrency());
        statement.setPeriod(cycle.periodLabel());
        statement.setSettleMonth(cycle.endMonth().toString());
        statement.setPeriodStart(cycle.periodStart()); statement.setPeriodEnd(cycle.periodEnd());
        statement.setDueDate(cycle.dueDate());
        statement.setAutoGenerated(auto ? 1 : 0);
        statement.setGrossAmount(cycle.items().stream().map(OpenItem::getGrossAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        statement.setRemark(remark == null ? "" : remark);
        FinStatementTemplate template = templateService.snapshotFor(first.getDirection(), first.getPartnerId());
        if (template != null) {
            statement.setTemplateId(template.getId());
            statement.setTemplateVersion(template.getVersion());
        }
        // 对账单号按账单所属月份编号（跨月账单取结束月），而不是按生成日期。
        statement.setStatementNo(numbers.nextMonth(
                "AR".equals(first.getDirection())
                        ? DocumentNumberService.Kind.STATEMENT_AR
                        : DocumentNumberService.Kind.STATEMENT_AP,
                cycle.endMonth()));
        finStatementMapper.insertStatement(statement);
        for (OpenItem item : cycle.items()) {
            if (cycle.dueDate() != null) finOpenItemMapper.setDueDate(item.getId(), cycle.dueDate());
            changed(finOpenItemMapper.setReconciliation(item.getId(), "OPEN", "IN_STATEMENT", statement.getId()));
            finStatementItemMapper.snapshot(statement.getId(), item.getId());
        }
        auditService.record("STATEMENT", statement.getId(), auto ? "AUTO_CREATE" : "CREATE",
                cycle.periodLabel() + " items=" + cycle.items().size());
        return requireStatement(statement.getId());
    }

    /**
     * 自动出单：只处理“期间已结束、已签收/已入库、未对账、未进入任何对账单”的记录。
     * 账单期间与出单日已过才生成，缺口月份没有记录时对应周期自然为空、不出单。
     */
    @Transactional
    @Override
    public int autoGenerate() {
        lockService.lock();
        LocalDate today = LocalDate.now();
        int created = 0;
        for (String direction : AUTO_DIRECTIONS) {
            for (FinanceModels.Profile profile : profileMapper.autoProfiles(direction)) {
                List<OpenItem> items = finOpenItemMapper.statementCandidates(direction, profile.getPartnerId());
                if (items.isEmpty()) continue;
                for (BillingCalendar.Cycle cycle : BillingCalendar.cycles(items, profile)) {
                    if (!cycle.periodEnd().isBefore(today) || cycle.issueDate().isAfter(today)) continue;
                    createStatement(cycle, "自动出单", true, profile);
                    created++;
                }
            }
        }
        return created;
    }

    @Override
    public Page<Statement> statements(Query q) { return new Page<>(finStatementMapper.statements(q), finStatementMapper.countStatements(q)); }

    @Override
    public StatementDetail statement(Long id) {
        return new StatementDetail(requireStatement(id), finStatementItemMapper.statementItems(id), finAllocationMapper.allocations(null, id));
    }

    @Transactional
    @Override
    public StatementDetail transition(Long id, String action) {
        lockService.lock();
        Statement s = requireStatement(id);
        if ("void".equals(action) && "VOID".equals(s.getStatus())) return statement(id);
        String expected, next;
        switch (action) {
            case "send" -> { expected = "DRAFT"; next = "SENT"; }
            case "confirm" -> { expected = "SENT"; next = "CONFIRMED"; }
            case "void" -> {
                if (!Set.of("DRAFT", "SENT").contains(s.getStatus())) throw bad("仅草稿或已发送对账单可以作废");
                expected = s.getStatus(); next = "VOID";
            }
            default -> throw bad("未知操作");
        }
        if (next.equals(s.getStatus())) return statement(id);
        if (!expected.equals(s.getStatus())) throw conflict("对账单状态已变化，请刷新");
        changed(finStatementMapper.statementStatus(id, expected, next));
        if ("CONFIRMED".equals(next) || "VOID".equals(next)) {
            for (OpenItem item : finStatementItemMapper.statementItems(id))
                changed(finOpenItemMapper.setReconciliation(item.getId(), "IN_STATEMENT", "VOID".equals(next) ? "OPEN" : "RECONCILED", "VOID".equals(next) ? null : id));
        }
        auditService.record("STATEMENT", id, action.toUpperCase(Locale.ROOT), "");
        return statement(id);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void voidForReversal(Long statementId) {
        lockService.lock();
        Statement statement = requireStatement(statementId);
        if ("VOID".equals(statement.getStatus())) return;
        if (!Set.of("DRAFT", "SENT").contains(statement.getStatus())) {
            throw conflict("该单据已生成对账单并已确认，不能撤销");
        }
        changed(finStatementMapper.statementStatus(
                statementId, statement.getStatus(), "VOID"));
        for (OpenItem item : finStatementItemMapper.statementItems(statementId)) {
            changed(finOpenItemMapper.setReconciliation(item.getId(), "IN_STATEMENT", "OPEN", null));
        }
        auditService.record("STATEMENT", statementId, "VOID_BY_REVERSAL",
                "来源单据撤销，原状态 " + statement.getStatus());
    }

    private Statement requireStatement(Long id) { Statement row = finStatementMapper.statement(id); if (row == null) throw missing(); return row; }
}
