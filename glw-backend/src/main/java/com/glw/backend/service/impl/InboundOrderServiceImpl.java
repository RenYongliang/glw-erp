package com.glw.backend.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.glw.backend.common.BusinessException;
import com.glw.backend.common.ErrorCode;
import com.glw.backend.converter.InboundOrderConverter;
import com.glw.backend.mapper.InboundOrderItemAllocMapper;
import com.glw.backend.mapper.InboundOrderMapper;
import com.glw.backend.mapper.ProductMapper;
import com.glw.backend.mapper.SupplierBrandMapper;
import com.glw.backend.mapper.SupplierMapper;
import com.glw.backend.mapper.SupplierProductMapper;
import com.glw.backend.model.dto.InboundOrderAllocationCreateDTO;
import com.glw.backend.model.dto.InboundOrderCreateDTO;
import com.glw.backend.model.dto.InboundOrderPageDTO;
import com.glw.backend.model.dto.InboundOrderSampleItemCreateDTO;
import com.glw.backend.model.entity.FinOpenItem;
import com.glw.backend.model.entity.InboundOrder;
import com.glw.backend.model.entity.InboundOrderItem;
import com.glw.backend.model.entity.InboundOrderItemAlloc;
import com.glw.backend.model.entity.Inventory;
import com.glw.backend.model.entity.Product;
import com.glw.backend.model.entity.PurchaseOrder;
import com.glw.backend.model.entity.PurchaseOrderItem;
import com.glw.backend.model.entity.Supplier;
import com.glw.backend.model.entity.SupplierBrand;
import com.glw.backend.model.entity.SupplierProduct;
import com.glw.backend.model.enums.InboundStatus;
import com.glw.backend.model.enums.InboundType;
import com.glw.backend.model.enums.PurchaseOrderStatus;
import com.glw.backend.model.enums.PurchaseReceiptStatus;
import com.glw.backend.model.enums.TaxIncluded;
import com.glw.backend.model.vo.InboundOrderItemAllocVO;
import com.glw.backend.model.vo.InboundOrderItemBatchVO;
import com.glw.backend.model.vo.InboundOrderVO;
import com.glw.backend.model.vo.InboundPurchaseOrderVO;
import com.glw.backend.service.DocumentNumberService;
import com.glw.backend.service.FinanceStatementService;
import com.glw.backend.service.InboundOrderItemAllocService;
import com.glw.backend.service.InboundOrderItemService;
import com.glw.backend.service.InboundOrderService;
import com.glw.backend.service.InventoryService;
import com.glw.backend.service.PurchaseOrderItemService;
import com.glw.backend.service.PurchaseOrderService;

import lombok.AllArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 入库表基础服务实现。 */
@Service
@Profile("!mock")
@AllArgsConstructor
public class InboundOrderServiceImpl extends ServiceImpl<InboundOrderMapper, InboundOrder>
        implements InboundOrderService {

    private static final String DEFAULT_CURRENCY = "CNY";

    private final InboundOrderItemService inboundOrderItemService;
    private final InboundOrderItemAllocService inboundOrderItemAllocService;
    private final InboundOrderItemAllocMapper inboundOrderItemAllocMapper;
    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseOrderItemService purchaseOrderItemService;
    private final InventoryService inventoryService;
    private final InboundOrderConverter inboundOrderConverter;
    private final ProductMapper productMapper;
    private final SupplierMapper supplierMapper;
    private final SupplierBrandMapper supplierBrandMapper;
    private final SupplierProductMapper supplierProductMapper;
    private final DocumentNumberService documentNumberService;
    private final com.glw.backend.service.FinanceOpenItemService financeService;
    private final FinanceStatementService statementService;

    @Override
    public InboundOrderVO detail(Long id, Long purchaseOrderId) {
        InboundOrder order = getById(id);
        if (order == null) throw new BusinessException(ErrorCode.NOT_FOUND, "入库单不存在");
        InboundOrderVO result = inboundOrderConverter.toVO(order);
        fillItems(List.of(result));
        if (purchaseOrderId != null) {
            if (result.getPurchaseOrders().stream().noneMatch(po -> po.getPurchaseOrderId().equals(purchaseOrderId)))
                throw new BusinessException(ErrorCode.NOT_FOUND, "该采购单不属于当前入库单");
            result.setItems(result.getItems().stream()
                    .map(item -> {
                        List<InboundOrderItemAllocVO> allocations = item.getAllocations().stream()
                                .filter(alloc -> alloc.getPurchaseOrderId().equals(purchaseOrderId))
                                .toList();
                        if (allocations.isEmpty()) return null;
                        item.setAllocations(allocations);
                        item.setInboundQuantity(allocations.stream()
                                .mapToInt(InboundOrderItemAllocVO::getInboundQuantity).sum());
                        return item;
                    })
                    .filter(Objects::nonNull)
                    .toList());
            result.setPurchaseOrders(result.getPurchaseOrders().stream()
                    .filter(po -> po.getPurchaseOrderId().equals(purchaseOrderId)).toList());
        }
        return result;
    }

    @Override
    public IPage<InboundOrderVO> pageInboundOrder(InboundOrderPageDTO pageDTO) {
        Page<InboundOrder> page = lambdaQuery()
                .eq(pageDTO.getId() != null, InboundOrder::getId, pageDTO.getId())
                .apply(pageDTO.getPurchaseOrderId() != null,
                        "EXISTS (SELECT 1 FROM inbound_order_item_alloc alloc WHERE alloc.inbound_order_id = inbound_order.id AND alloc.purchase_order_id = {0})", pageDTO.getPurchaseOrderId())
                .apply(StringUtils.hasText(pageDTO.getPurchaseOrderNo()),
                        "EXISTS (SELECT 1 FROM inbound_order_item_alloc alloc WHERE alloc.inbound_order_id = inbound_order.id AND alloc.purchase_order_no = {0})", pageDTO.getPurchaseOrderNo())
                .eq(pageDTO.getSupplierId() != null, InboundOrder::getSupplierId, pageDTO.getSupplierId())
                .like(StringUtils.hasText(pageDTO.getSupplierName()), InboundOrder::getSupplierName, pageDTO.getSupplierName())
                .eq(pageDTO.getInboundType() != null, InboundOrder::getInboundType, pageDTO.getInboundType())
                .eq(pageDTO.getStatus() != null, InboundOrder::getStatus, pageDTO.getStatus())
                .ge(StringUtils.hasText(pageDTO.getInboundTimeStart()), InboundOrder::getInboundTime, pageDTO.getInboundTimeStart())
                .le(StringUtils.hasText(pageDTO.getInboundTimeEnd()), InboundOrder::getInboundTime, pageDTO.getInboundTimeEnd())
                .orderByDesc(InboundOrder::getInboundTime)
                .orderByDesc(InboundOrder::getId)
                .page(pageDTO.toPage());

        IPage<InboundOrderVO> result = page.convert(inboundOrderConverter::toVO);
        fillItems(result.getRecords());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InboundOrderVO createInboundOrder(InboundOrderCreateDTO createDTO) {
        String requestKey = StringUtils.hasText(createDTO.getRequestKey())
                ? createDTO.getRequestKey().trim() : java.util.UUID.randomUUID().toString();
        if (baseMapper != null) {
            InboundOrder existing = getOne(
                    Wrappers.<InboundOrder>lambdaQuery().eq(InboundOrder::getRequestKey, requestKey));
            if (existing != null) return detail(existing.getId(), null);
        }
        InboundType inboundType = createDTO.getInboundType() == null
                ? InboundType.PURCHASE
                : createDTO.getInboundType();
        if (inboundType == InboundType.SAMPLE) {
            return createSampleInbound(createDTO, requestKey);
        }
        if (CollectionUtils.isEmpty(createDTO.getPurchaseOrderIds())
                || CollectionUtils.isEmpty(createDTO.getAllocations())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "采购入库需选择采购订单并填写本次入库明细");
        }
        List<Long> purchaseIds = createDTO.getPurchaseOrderIds().stream().distinct().sorted().toList();
        if (purchaseIds.size() != createDTO.getPurchaseOrderIds().size())
            throw new BusinessException(ErrorCode.BAD_REQUEST, "采购订单不可重复选择");
        // Lock orders in a stable order before checking their remaining quantities.
        List<PurchaseOrder> purchaseOrders = purchaseOrderService.lambdaQuery()
                .in(PurchaseOrder::getId, purchaseIds).orderByAsc(PurchaseOrder::getId).last("FOR UPDATE").list();
        if (purchaseOrders.size() != purchaseIds.size())
            throw new BusinessException(ErrorCode.NOT_FOUND, "采购订单不存在");
        PurchaseOrder supplierOrder = purchaseOrders.getFirst();
        if (purchaseOrders.stream().anyMatch(order -> !Objects.equals(order.getSupplierId(), supplierOrder.getSupplierId())))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "同一入库单只能关联同一供应商的采购订单");
        if (purchaseOrders.stream().anyMatch(order -> order.getOrderStatus() == PurchaseOrderStatus.CANCELLED))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已取消的采购订单不能入库");
        if (purchaseOrders.stream().anyMatch(order -> order.getOrderStatus() == PurchaseOrderStatus.PENDING_APPROVAL))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "待审核的采购订单不能入库");
        if (purchaseOrders.stream().anyMatch(order -> order.getOrderStatus() == PurchaseOrderStatus.COMPLETED))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已完结的采购订单不能再次入库");
        Map<Long, PurchaseOrder> purchaseOrderMap = purchaseOrders.stream()
                .collect(Collectors.toMap(PurchaseOrder::getId, order -> order));

        List<PurchaseOrderItem> orderItems = purchaseOrderItemService.lambdaQuery()
                .in(PurchaseOrderItem::getPurchaseOrderId, purchaseIds)
                .orderByAsc(PurchaseOrderItem::getId)
                .list();
        Map<Long, PurchaseOrderItem> orderItemMap = orderItems.stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getId, item -> item));
        Map<Long, Long> receivedMap = inboundOrderItemAllocMapper
                .sumCompletedByPurchaseOrderIds(purchaseIds)
                .stream()
                .collect(Collectors.toMap(
                        InboundOrderItemAllocMapper.ReceivedQuantity::purchaseOrderItemId,
                        InboundOrderItemAllocMapper.ReceivedQuantity::quantity));

        validateAllocations(createDTO, orderItemMap, purchaseOrderMap, receivedMap);
        Set<Long> allocatedOrders = createDTO.getAllocations().stream()
                .map(item -> orderItemMap.get(item.getPurchaseOrderItemId()).getPurchaseOrderId()).collect(Collectors.toSet());
        if (!allocatedOrders.equals(new HashSet<>(purchaseIds)))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "每个关联采购单都必须有本次入库明细");
        List<Long> productIds = createDTO.getAllocations().stream()
                .map(item -> orderItemMap.get(item.getPurchaseOrderItemId()).getProductId()).distinct().sorted().toList();
        productMapper.selectList(Wrappers.<Product>lambdaQuery().in(Product::getId, productIds)
                .orderByAsc(Product::getId).last("FOR UPDATE"));
        LocalDateTime inboundTime = parseInboundTime(createDTO.getInboundTime());

        InboundOrder inboundOrder = new InboundOrder();
        inboundOrder.setSupplierId(supplierOrder.getSupplierId());
        inboundOrder.setSupplierName(supplierOrder.getSupplierName());
        inboundOrder.setInboundType(InboundType.PURCHASE);
        inboundOrder.setWarehouseCode(com.glw.backend.common.WarehouseDefaults.CODE);
        inboundOrder.setWarehouseName(com.glw.backend.common.WarehouseDefaults.NAME);
        inboundOrder.setRequestKey(requestKey);
        inboundOrder.setStatus(InboundStatus.COMPLETED);
        inboundOrder.setInboundTime(inboundTime);
        inboundOrder.setVersion(0);
        inboundOrder.setInboundOrderNo(documentNumberService.next(DocumentNumberService.Kind.INBOUND, inboundTime));
        save(inboundOrder);

        // One product line per product, allocations are kept as the financial/business split.
        Map<Long, List<InboundOrderAllocationCreateDTO>> allocationsByProduct =
                createDTO.getAllocations().stream().collect(Collectors.groupingBy(
                        allocation -> orderItemMap.get(allocation.getPurchaseOrderItemId()).getProductId(),
                        LinkedHashMap::new, Collectors.toList()));
        Map<Long, InboundOrderItem> itemByProduct = new HashMap<>();
        for (Map.Entry<Long, List<InboundOrderAllocationCreateDTO>> entry : allocationsByProduct.entrySet()) {
            List<InboundOrderAllocationCreateDTO> allocations = entry.getValue();
            PurchaseOrderItem sample = orderItemMap.get(allocations.getFirst().getPurchaseOrderItemId());
            int quantity = allocations.stream().mapToInt(this::allocationQuantity).sum();
            InboundOrderItem item = new InboundOrderItem();
            item.setInboundOrderId(inboundOrder.getId());
            item.setProductId(entry.getKey());
            item.setBrand(sample.getBrand());
            item.setPartNo(sample.getPartNo());
            item.setPackageType(sample.getPackageType());
            item.setInboundQuantity(quantity);
            inboundOrderItemService.save(item);
            itemByProduct.put(entry.getKey(), item);
        }

        Map<Long, Long> receivedAfter = new HashMap<>(receivedMap);
        List<InboundOrderItemAlloc> allocations = new ArrayList<>();
        for (InboundOrderAllocationCreateDTO allocationDTO : createDTO.getAllocations()) {
            PurchaseOrderItem orderItem = orderItemMap.get(allocationDTO.getPurchaseOrderItemId());
            PurchaseOrder purchaseOrder = purchaseOrderMap.get(orderItem.getPurchaseOrderId());
            InboundOrderItem orderItemLine = itemByProduct.get(orderItem.getProductId());
            int quantity = allocationQuantity(allocationDTO);
            receivedAfter.merge(orderItem.getId(), (long) quantity, Long::sum);

            InboundOrderItemAlloc allocation = new InboundOrderItemAlloc();
            allocation.setInboundOrderId(inboundOrder.getId());
            allocation.setInboundOrderItemId(orderItemLine.getId());
            allocation.setPurchaseOrderId(purchaseOrder.getId());
            allocation.setPurchaseOrderNo(purchaseOrder.getPurchaseOrderNo());
            allocation.setPurchaseOrderItemId(orderItem.getId());
            allocation.setDateCode(allocationDTO.getDateCode().trim());
            allocation.setLotCode(allocationDTO.getLotCode().trim());
            allocation.setAllocatedQuantity(quantity);
            allocation.setUnitPrice(orderItem.getUnitPrice());
            // 入库明细保留含税口径快照，但口径取整张采购订单，而不是订单行。
            allocation.setTaxIncluded(purchaseOrder.getTaxIncluded());
            allocation.setTaxRate(orderItem.getTaxRate());
            allocation.setAmount(amount(orderItem.getUnitPrice(), quantity));
            allocation.setCurrency(DEFAULT_CURRENCY);
            inboundOrderItemAllocService.save(allocation);
            allocations.add(allocation);
        }
        createInventoryBatches(allocations, orderItemMap, inboundTime);

        for (PurchaseOrder purchaseOrder : purchaseOrders) {
            List<PurchaseOrderItem> items = orderItems.stream()
                    .filter(item -> item.getPurchaseOrderId().equals(purchaseOrder.getId())).toList();
            long totalReceivedAfter = items.stream().mapToLong(item -> receivedAfter.getOrDefault(item.getId(), 0L)).sum();
            purchaseOrder.setReceiptStatus(resolveReceiptStatus(items, totalReceivedAfter));
            if (!purchaseOrderService.updateById(purchaseOrder))
                throw new BusinessException(ErrorCode.CONFLICT, "采购订单已发生变化，请刷新后重试");
        }
        financeService.project("AP", inboundOrder.getId());
        // 收货状态变化后重算订单生命周期（全部收货且已付款则为已完结）。
        purchaseOrders.forEach(order -> purchaseOrderService.refreshCompletionStatus(order.getId()));
        InboundOrderVO result = inboundOrderConverter.toVO(inboundOrder);
        fillItems(List.of(result));
        return result;
    }

    /**
     * 样品入库：不关联采购单，产品、批次和数量全部由用户填写，库存成本记为 0。
     */
    private InboundOrderVO createSampleInbound(InboundOrderCreateDTO createDTO, String requestKey) {
        List<InboundOrderSampleItemCreateDTO> inputs = createDTO.getItems() == null
                ? List.of()
                : createDTO.getItems();
        if (inputs.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请添加至少一个样品入库产品");
        }
        if (inputs.size() > 1000) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "样品入库明细不能超过 1000 行");
        }
        if (createDTO.getSupplierId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择样品供应商");
        }
        Supplier supplier = supplierMapper.selectById(createDTO.getSupplierId());
        if (supplier == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "供应商不存在");
        }

        Map<Long, List<InboundOrderSampleItemCreateDTO>> byProduct = new LinkedHashMap<>();
        Map<Long, Integer> quantityByProduct = new HashMap<>();
        Set<String> batchKeys = new HashSet<>();
        for (InboundOrderSampleItemCreateDTO input : inputs) {
            if (input == null || input.getProductId() == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择样品入库产品");
            }
            int quantity = input.getQuantity() == null ? 0 : input.getQuantity();
            if (quantity < 1 || quantity > 100_000_000) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "样品入库数量须为 1 至 100000000 的整数");
            }
            String dateCode = trimToEmpty(input.getDateCode());
            String lotCode = trimToEmpty(input.getLotCode());
            if (dateCode.length() > 32 || lotCode.length() > 64) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "样品批次编码超出长度限制");
            }
            String batchKey = input.getProductId() + "|"
                    + dateCode.toLowerCase(Locale.ROOT) + '|' + lotCode.toLowerCase(Locale.ROOT);
            if (!batchKeys.add(batchKey)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "同一产品的样品批次编码不可重复");
            }
            byProduct.computeIfAbsent(input.getProductId(), ignored -> new ArrayList<>()).add(input);
            long total = (long) quantityByProduct.getOrDefault(input.getProductId(), 0) + quantity;
            if (total > Integer.MAX_VALUE) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "样品入库数量超出允许范围");
            }
            quantityByProduct.put(input.getProductId(), (int) total);
        }

        List<Long> productIds = byProduct.keySet().stream().sorted().toList();
        List<Product> productRows = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .in(Product::getId, productIds)
                .orderByAsc(Product::getId)
                .last("FOR UPDATE"));
        if (productRows.size() != productIds.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "样品产品不存在");
        }
        Map<Long, Product> productMap = productRows.stream()
                .collect(Collectors.toMap(Product::getId, product -> product));
        // 收到样品即代表该供应商能供应这些型号，供货关系由系统自动建立，无需用户再手工维护。
        ensureSupplyLinks(supplier, productRows);
        LocalDateTime inboundTime = parseInboundTime(createDTO.getInboundTime());

        InboundOrder inboundOrder = new InboundOrder();
        inboundOrder.setSupplierId(supplier.getId());
        inboundOrder.setSupplierName(supplier.getName());
        inboundOrder.setInboundType(InboundType.SAMPLE);
        inboundOrder.setWarehouseCode(com.glw.backend.common.WarehouseDefaults.CODE);
        inboundOrder.setWarehouseName(com.glw.backend.common.WarehouseDefaults.NAME);
        inboundOrder.setRequestKey(requestKey);
        inboundOrder.setStatus(InboundStatus.COMPLETED);
        inboundOrder.setInboundTime(inboundTime);
        inboundOrder.setVersion(0);
        inboundOrder.setInboundOrderNo(documentNumberService.next(DocumentNumberService.Kind.INBOUND, inboundTime));
        save(inboundOrder);

        for (Map.Entry<Long, List<InboundOrderSampleItemCreateDTO>> entry : byProduct.entrySet()) {
            Product product = productMap.get(entry.getKey());
            InboundOrderItem item = new InboundOrderItem();
            item.setInboundOrderId(inboundOrder.getId());
            item.setProductId(entry.getKey());
            item.setBrand(trimToEmpty(product.getBrand()));
            item.setPartNo(trimToEmpty(product.getPartNo()));
            item.setPackageType(trimToEmpty(product.getPackageType()));
            item.setInboundQuantity(quantityByProduct.get(entry.getKey()));
            inboundOrderItemService.save(item);

            for (InboundOrderSampleItemCreateDTO input : entry.getValue()) {
                Inventory inventory = new Inventory();
                inventory.setProductId(entry.getKey());
                inventory.setWarehouseCode(com.glw.backend.common.WarehouseDefaults.CODE);
                inventory.setWarehouseName(com.glw.backend.common.WarehouseDefaults.NAME);
                inventory.setDateCode(trimToEmpty(input.getDateCode()));
                inventory.setLotCode(trimToEmpty(input.getLotCode()));
                inventory.setBatchNo(nextBatchNo(entry.getKey(), inboundTime));
                inventory.setInboundOrderItemId(item.getId());
                // 样品不产生采购成本。
                inventory.setUnitCost(BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
                inventory.setInitialQuantity(input.getQuantity());
                inventory.setQuantity(input.getQuantity());
                inventory.setReservedQuantity(0);
                inventory.setVersion(0);
                inventoryService.save(inventory);
            }
        }

        InboundOrderVO result = inboundOrderConverter.toVO(inboundOrder);
        fillItems(List.of(result));
        return result;
    }

    /**
     * 样品入库自动补齐供应商品牌与供应商产品：后续采购下单可直接选到这些型号，
     * 供应商页面也能看到供货关系，不需要用户再到供应商产品里手工添加。
     */
    private void ensureSupplyLinks(Supplier supplier, List<Product> products) {
        List<Long> brandIds = products.stream()
                .map(Product::getBrandId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (!brandIds.isEmpty()) {
            Set<Long> linkedBrands = supplierBrandMapper.selectList(
                            Wrappers.<SupplierBrand>lambdaQuery()
                                    .eq(SupplierBrand::getSupplierId, supplier.getId())
                                    .in(SupplierBrand::getBrandId, brandIds))
                    .stream()
                    .map(SupplierBrand::getBrandId)
                    .collect(Collectors.toSet());
            for (Long brandId : brandIds) {
                if (linkedBrands.contains(brandId)) continue;
                SupplierBrand link = new SupplierBrand();
                link.setSupplierId(supplier.getId());
                link.setBrandId(brandId);
                link.setVersion(0);
                insertIgnoreDuplicate(() -> supplierBrandMapper.insert(link));
            }
        }

        List<Long> productIds = products.stream().map(Product::getId).sorted().toList();
        Set<Long> linkedProducts = supplierProductMapper.selectList(
                        Wrappers.<SupplierProduct>lambdaQuery()
                                .eq(SupplierProduct::getSupplierId, supplier.getId())
                                .in(SupplierProduct::getProductId, productIds))
                .stream()
                .map(SupplierProduct::getProductId)
                .collect(Collectors.toSet());
        for (Long productId : productIds) {
            if (linkedProducts.contains(productId)) continue;
            SupplierProduct link = new SupplierProduct();
            link.setSupplierId(supplier.getId());
            link.setProductId(productId);
            // 产品还没有任何供货关系时，这条自动作为主供。
            link.setIsPrimary(supplierProductMapper.selectCount(
                    Wrappers.<SupplierProduct>lambdaQuery()
                            .eq(SupplierProduct::getProductId, productId)) == 0);
            link.setVersion(0);
            insertIgnoreDuplicate(() -> supplierProductMapper.insert(link));
        }
    }

    private void insertIgnoreDuplicate(Runnable insert) {
        try {
            insert.run();
        } catch (DuplicateKeyException ignored) {
            // 并发入库时另一笔请求已经建立同一供货关系。
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reverseInboundOrder(Long id) {
        InboundOrder inbound = getOne(
                Wrappers.<InboundOrder>lambdaQuery()
                        .eq(InboundOrder::getId, id)
                        .last("FOR UPDATE"));
        if (inbound == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "入库单不存在");
        }
        if (inbound.getStatus() != InboundStatus.COMPLETED) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅已入库的单据可以撤销");
        }
        List<InboundOrderItemAlloc> allocations = inboundOrderItemAllocService.lambdaQuery()
                .eq(InboundOrderItemAlloc::getInboundOrderId, id)
                .list();
        List<Long> purchaseIds = allocations.stream()
                .map(InboundOrderItemAlloc::getPurchaseOrderId)
                .distinct()
                .sorted()
                .toList();
        // 与入库创建使用同一把采购订单锁，保证收货状态重算不会被并发入库打断。
        if (!purchaseIds.isEmpty()) {
            List<PurchaseOrder> locked = purchaseOrderService.lambdaQuery()
                    .in(PurchaseOrder::getId, purchaseIds)
                    .orderByAsc(PurchaseOrder::getId)
                    .last("FOR UPDATE")
                    .list();
            if (locked.size() != purchaseIds.size()) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "采购订单不存在");
            }
        }
        List<InboundOrderItem> items = inboundOrderItemService.lambdaQuery()
                .eq(InboundOrderItem::getInboundOrderId, id)
                .list();
        List<Long> itemIds = items.stream().map(InboundOrderItem::getId).toList();
        List<Inventory> inventories = itemIds.isEmpty()
                ? List.of()
                : inventoryService.lambdaQuery()
                        .in(Inventory::getInboundOrderItemId, itemIds)
                        .list();
        for (Inventory inventory : inventories) {
            int initial = inventory.getInitialQuantity() == null
                    ? inventory.getQuantity()
                    : inventory.getInitialQuantity();
            int reserved = inventory.getReservedQuantity() == null
                    ? 0
                    : inventory.getReservedQuantity();
            if (!Objects.equals(inventory.getQuantity(), initial) || reserved > 0) {
                throw new BusinessException(
                        ErrorCode.CONFLICT,
                        "入库批次 " + inventory.getBatchNo() + " 已有出库或预占，不能撤销");
            }
        }

        // 已进对账单的，未确认则整体作废，已确认则拒绝撤销。
        List<FinOpenItem> openItems = financeService.lambdaQuery()
                .eq(FinOpenItem::getSourceType, "INBOUND")
                .eq(FinOpenItem::getSourceId, id)
                .list();
        for (FinOpenItem item : openItems) {
            if (item.getSettledAmount() != null && item.getSettledAmount().signum() > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "该入库单的应付已付款核销，不能撤销");
            }
        }
        openItems.stream()
                .map(FinOpenItem::getStatementId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(statementService::voidForReversal);
        financeService.discard("AP", id);

        if (!itemIds.isEmpty()) {
            inventoryService.remove(
                    Wrappers.<Inventory>lambdaQuery()
                            .in(Inventory::getInboundOrderItemId, itemIds));
        }
        int deleted = baseMapper.delete(
                Wrappers.<InboundOrder>lambdaQuery()
                        .eq(InboundOrder::getId, id)
                        .eq(InboundOrder::getStatus, InboundStatus.COMPLETED));
        if (deleted == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "入库单已发生变化，请刷新后重试");
        }
        inboundOrderItemAllocService.remove(
                Wrappers.<InboundOrderItemAlloc>lambdaQuery()
                        .eq(InboundOrderItemAlloc::getInboundOrderId, id));
        inboundOrderItemService.remove(
                Wrappers.<InboundOrderItem>lambdaQuery()
                        .eq(InboundOrderItem::getInboundOrderId, id));

        if (purchaseIds.isEmpty()) return;
        Map<Long, Long> receivedAfter = inboundOrderItemAllocMapper
                .sumCompletedByPurchaseOrderIds(purchaseIds)
                .stream()
                .collect(Collectors.toMap(
                        InboundOrderItemAllocMapper.ReceivedQuantity::purchaseOrderItemId,
                        InboundOrderItemAllocMapper.ReceivedQuantity::quantity));
        Map<Long, PurchaseOrder> lockedOrders = purchaseOrderService.lambdaQuery()
                .in(PurchaseOrder::getId, purchaseIds)
                .list()
                .stream()
                .collect(Collectors.toMap(PurchaseOrder::getId, order -> order));
        for (Long purchaseId : purchaseIds) {
            PurchaseOrder purchaseOrder = lockedOrders.get(purchaseId);
            if (purchaseOrder == null) continue;
            List<PurchaseOrderItem> orderItems = purchaseOrderItemService.lambdaQuery()
                    .eq(PurchaseOrderItem::getPurchaseOrderId, purchaseId)
                    .list();
            long received = orderItems.stream()
                    .mapToLong(item -> receivedAfter.getOrDefault(item.getId(), 0L))
                    .sum();
            purchaseOrder.setReceiptStatus(received <= 0
                    ? PurchaseReceiptStatus.PENDING_RECEIPT
                    : resolveReceiptStatus(orderItems, received));
            if (!purchaseOrderService.updateById(purchaseOrder)) {
                throw new BusinessException(ErrorCode.CONFLICT, "采购订单已发生变化，请刷新后重试");
            }
            purchaseOrderService.refreshCompletionStatus(purchaseId);
        }
    }

    /**
     * 同一入库单内按“产品 + Date Code + Lot Code + 含税单位成本”生成库存记录，不跨入库单汇总。
     */
    private void createInventoryBatches(
            List<InboundOrderItemAlloc> allocations,
            Map<Long, PurchaseOrderItem> orderItemMap,
            LocalDateTime inboundTime) {
        Map<InventoryBatchKey, List<InboundOrderItemAlloc>> groups = new LinkedHashMap<>();
        for (InboundOrderItemAlloc allocation : allocations) {
            PurchaseOrderItem orderItem = orderItemMap.get(allocation.getPurchaseOrderItemId());
            BigDecimal cost = taxInclusiveCost(allocation.getUnitPrice(), allocation.getTaxIncluded(), allocation.getTaxRate());
            InventoryBatchKey key = new InventoryBatchKey(
                    orderItem.getProductId(),
                    allocation.getDateCode(),
                    allocation.getLotCode(),
                    cost.toPlainString());
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(allocation);
        }
        for (Map.Entry<InventoryBatchKey, List<InboundOrderItemAlloc>> entry : groups.entrySet()) {
            InventoryBatchKey key = entry.getKey();
            List<InboundOrderItemAlloc> rows = entry.getValue();
            InboundOrderItemAlloc first = rows.getFirst();
            int quantity = rows.stream().mapToInt(InboundOrderItemAlloc::getAllocatedQuantity).sum();
            Inventory inventory = new Inventory();
            inventory.setProductId(key.productId());
            inventory.setWarehouseCode(com.glw.backend.common.WarehouseDefaults.CODE);
            inventory.setWarehouseName(com.glw.backend.common.WarehouseDefaults.NAME);
            inventory.setDateCode(key.dateCode());
            inventory.setLotCode(key.lotCode());
            inventory.setBatchNo(nextBatchNo(key.productId(), inboundTime));
            inventory.setInboundOrderItemId(first.getInboundOrderItemId());
            inventory.setUnitCost(new BigDecimal(key.unitCost()));
            inventory.setInitialQuantity(quantity);
            inventory.setQuantity(quantity);
            inventory.setReservedQuantity(0);
            inventory.setVersion(0);
            inventoryService.save(inventory);
        }
    }

    private void validateAllocations(
            InboundOrderCreateDTO createDTO,
            Map<Long, PurchaseOrderItem> orderItemMap,
            Map<Long, PurchaseOrder> purchaseOrderMap,
            Map<Long, Long> receivedMap) {
        Map<Long, Long> requestedByPurchaseItem = new HashMap<>();
        Set<String> allocationKeys = new HashSet<>();
        for (InboundOrderAllocationCreateDTO allocationDTO : createDTO.getAllocations()) {
            PurchaseOrderItem orderItem = orderItemMap.get(allocationDTO.getPurchaseOrderItemId());
            if (orderItem == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "入库产品不属于当前采购订单");
            }
            PurchaseOrder purchaseOrder = purchaseOrderMap.get(orderItem.getPurchaseOrderId());
            taxInclusiveCost(orderItem.getUnitPrice(), purchaseOrder.getTaxIncluded(), orderItem.getTaxRate());
            String dateCode = allocationDTO.getDateCode().trim();
            String lotCode = allocationDTO.getLotCode().trim();
            String key = allocationDTO.getPurchaseOrderItemId() + "|"
                    + dateCode.toLowerCase(Locale.ROOT) + '|' + lotCode.toLowerCase(Locale.ROOT);
            if (!allocationKeys.add(key)) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "产品 " + orderItem.getPartNo() + " 的批次明细不可重复");
            }
            long quantity = allocationQuantity(allocationDTO);
            if (quantity < 1 || quantity > Integer.MAX_VALUE) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "产品 " + orderItem.getPartNo() + " 的入库数量不正确");
            }
            requestedByPurchaseItem.merge(orderItem.getId(), quantity, Long::sum);
        }
        for (Map.Entry<Long, Long> entry : requestedByPurchaseItem.entrySet()) {
            PurchaseOrderItem orderItem = orderItemMap.get(entry.getKey());
            long remaining = orderItem.getQuantity() - receivedMap.getOrDefault(orderItem.getId(), 0L);
            if (entry.getValue() > remaining) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "产品 " + orderItem.getPartNo() + " 的入库数量不能超过待入库数量");
            }
        }
    }

    private int allocationQuantity(InboundOrderAllocationCreateDTO allocation) {
        return allocation.getAllocatedQuantity();
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private record InventoryBatchKey(Long productId, String dateCode, String lotCode, String unitCost) {}

    private BigDecimal taxInclusiveCost(BigDecimal price, TaxIncluded taxIncluded, Integer taxRate) {
        if (price == null || price.signum() < 0 || taxIncluded == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请补全采购单价及是否含税，才能计算含税库存成本");
        }
        // 未税单价仅在填写税率时换算为含税成本；未填税率按未税金额入库。
        if (taxIncluded == TaxIncluded.EXCLUDED && taxRate != null) {
            if (taxRate < 0 || taxRate > 100) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "未税采购单价需填写 0 至 100 的税率");
            }
            price = price.multiply(BigDecimal.ONE.add(BigDecimal.valueOf(taxRate).movePointLeft(2)));
        }
        BigDecimal cost = price.setScale(4, RoundingMode.HALF_UP);
        if (cost.compareTo(new BigDecimal("99999999.9999")) > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "含税库存成本超出允许范围");
        }
        return cost;
    }

    private BigDecimal amount(BigDecimal unitPrice, int quantity) {
        BigDecimal price = unitPrice == null ? BigDecimal.ZERO : unitPrice;
        return price.multiply(BigDecimal.valueOf(quantity)).setScale(4, RoundingMode.HALF_UP);
    }

    private LocalDateTime parseInboundTime(String value) {
        if (!StringUtils.hasText(value)) return LocalDateTime.now();
        try {
            return LocalDateTime.parse(value.trim().replace(' ', 'T'));
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "入库时间格式不正确");
        }
    }

    private PurchaseReceiptStatus resolveReceiptStatus(
            List<PurchaseOrderItem> orderItems, long totalReceivedAfter) {
        long totalQuantity = orderItems.stream()
                .filter(Objects::nonNull)
                .mapToLong(PurchaseOrderItem::getQuantity)
                .sum();
        return totalReceivedAfter >= totalQuantity
                ? PurchaseReceiptStatus.RECEIVED
                : PurchaseReceiptStatus.PARTIALLY_RECEIVED;
    }

    private String nextBatchNo(Long productId, LocalDateTime inboundTime) {
        String prefix = "BAT"
                + inboundTime.format(DateTimeFormatter.ofPattern("yyMMdd"))
                + String.format("%05d", productId);
        int nextSequence = inventoryService.lambdaQuery()
                .likeRight(Inventory::getBatchNo, prefix)
                .last("FOR UPDATE")
                .list()
                .stream()
                .map(Inventory::getBatchNo)
                .filter(batchNo -> batchNo.length() > prefix.length())
                .map(batchNo -> batchNo.substring(prefix.length()))
                .filter(suffix -> suffix.chars().allMatch(Character::isDigit))
                .mapToInt(suffix -> Integer.parseInt(suffix))
                .max()
                .orElse(0) + 1;
        if (nextSequence > 999) {
            throw new BusinessException(ErrorCode.CONFLICT, "该产品当日库存批次号已用完");
        }
        return prefix + String.format("%03d", nextSequence);
    }

    private void fillItems(List<InboundOrderVO> records) {
        if (CollectionUtils.isEmpty(records)) return;

        List<Long> orderIds = records.stream().map(InboundOrderVO::getId).toList();
        Map<Long, List<InboundOrderItem>> items = inboundOrderItemService.lambdaQuery()
                .in(InboundOrderItem::getInboundOrderId, orderIds)
                .orderByAsc(InboundOrderItem::getId)
                .list()
                .stream()
                .collect(Collectors.groupingBy(InboundOrderItem::getInboundOrderId));
        List<Long> itemIds = items.values().stream()
                .flatMap(List::stream)
                .map(InboundOrderItem::getId)
                .toList();
        Map<Long, List<InboundOrderItemAlloc>> allocations = itemIds.isEmpty() ? Map.of()
                : inboundOrderItemAllocService.lambdaQuery()
                        .in(InboundOrderItemAlloc::getInboundOrderItemId, itemIds)
                        .orderByAsc(InboundOrderItemAlloc::getId)
                        .list()
                        .stream()
                        .collect(Collectors.groupingBy(InboundOrderItemAlloc::getInboundOrderItemId));
        Map<Long, List<Inventory>> inventories = itemIds.isEmpty() ? Map.of()
                : inventoryService.lambdaQuery()
                        .in(Inventory::getInboundOrderItemId, itemIds)
                        .orderByAsc(Inventory::getId)
                        .list()
                        .stream()
                        .collect(Collectors.groupingBy(Inventory::getInboundOrderItemId));
        records.forEach(order -> {
            Map<Long, InboundPurchaseOrderVO> purchaseOrders = new TreeMap<>();
            items.getOrDefault(order.getId(), List.of()).stream()
                    .flatMap(item -> allocations.getOrDefault(item.getId(), List.of()).stream())
                    .forEach(allocation -> purchaseOrders.computeIfAbsent(allocation.getPurchaseOrderId(), id -> {
                        var vo = new InboundPurchaseOrderVO();
                        vo.setPurchaseOrderId(id);
                        vo.setPurchaseOrderNo(allocation.getPurchaseOrderNo());
                        return vo;
                    }));
            order.setPurchaseOrders(List.copyOf(purchaseOrders.values()));
            order.setItems(
                items.getOrDefault(order.getId(), List.of()).stream()
                        .map(item -> {
                            var itemVO = inboundOrderConverter.toItemVO(item);
                            itemVO.setAllocations(
                                    allocations.getOrDefault(item.getId(), List.of()).stream()
                                            .map(inboundOrderConverter::toAllocVO)
                                            .toList());
                            itemVO.setBatches(
                                    inventories.getOrDefault(item.getId(), List.of()).stream()
                                            .map(inventory -> {
                                                var batchVO = new InboundOrderItemBatchVO();
                                                batchVO.setId(inventory.getId());
                                                batchVO.setDateCode(inventory.getDateCode());
                                                batchVO.setLotCode(inventory.getLotCode());
                                                batchVO.setQuantity(inventory.getInitialQuantity() == null
                                                        ? inventory.getQuantity()
                                                        : inventory.getInitialQuantity());
                                                batchVO.setUnitCost(inventory.getUnitCost());
                                                return batchVO;
                                            })
                                            .toList());
                            return itemVO;
                        })
                        .toList());
        });
    }
}
