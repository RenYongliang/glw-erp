-- 2026-12-12 客户座机与客户专属对账单模板
--
-- 本次改动：
--   1. customer 新增 landline（客户座机）字段，用于对账单“电话”栏；
--   2. 补全深圳市勤泰智能信息技术有限公司的座机；
--   3. 新增铭泰（PDF）、勤泰（XLSX）客户专属对账单模板记录。
--
-- 执行前：
--   1. 必须备份数据库；
--   2. 在项目实际使用的库执行（默认 glw）；
--   3. 使用支持 DELIMITER 的 mysql 客户端，并指定 utf8mb4：
--      mysql --default-character-set=utf8mb4 -uroot -p glw < 本文件
--   4. 本脚本可重复执行：已存在的列、模板记录会自动跳过；
--   5. 不要用 glw.sql / full_data.sql 代替本脚本。
--
-- 说明：模板 file_key 指向后端 classpath 资源，需同时部署包含
--       statement-templates/mingtai-AR.pdf 与 qintai-AR-202611.xlsx 的后端版本。

USE `glw`;

DELIMITER $$

DROP PROCEDURE IF EXISTS `glw_migrate_20261212_customer_landline`$$
CREATE PROCEDURE `glw_migrate_20261212_customer_landline`()
BEGIN
  DECLARE v_exists INT DEFAULT 0;
  DECLARE v_customer_id BIGINT DEFAULT NULL;

  -- 1. customer.landline
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'landline';
  IF v_exists = 0 THEN
    ALTER TABLE `customer`
      ADD COLUMN `landline` varchar(32) NULL DEFAULT NULL COMMENT '客户座机' AFTER `contact_phone`;
  END IF;

  -- 2. 补全勤泰座机（仅当当前为空，避免覆盖线上已维护的数据）
  UPDATE `customer`
  SET `landline` = '0755-23283548'
  WHERE `name` LIKE '%勤泰%'
    AND (`landline` IS NULL OR `landline` = '');

  -- 3. 铭泰：客户专属 PDF 对账单模板
  SELECT `id` INTO v_customer_id
  FROM `customer`
  WHERE `name` LIKE '%铭泰%'
  ORDER BY `id` LIMIT 1;

  IF v_customer_id IS NOT NULL THEN
    INSERT INTO `fin_statement_template`
      (`direction`, `doc_type`, `partner_id`, `format`, `name`, `version`, `file_key`, `file_name`, `layout_json`, `is_default`, `enabled`, `deleted`)
    SELECT 'AR', 'STATEMENT', v_customer_id, 'PDF', '深圳铭泰对账单', 1,
           'classpath:statement-templates/mingtai-AR.pdf', 'mingtai-AR.pdf',
           '{"page":{"size":"A4","orientation":"PORTRAIT","marginMm":10,"gridMm":3},"components":[{"id":"title","type":"text","x":20,"y":28,"w":170,"h":12,"text":"{{company.name}}","fontSize":22,"bold":false,"align":"center"},{"id":"subtitle","type":"text","x":20,"y":40,"w":170,"h":9,"text":"{{header.periodLabel}}对账单","fontSize":16,"bold":false,"align":"center"},{"id":"date","type":"field","x":105,"y":55,"w":85,"h":7,"label":"对账日期：","field":"header.statementDateLabel","fontSize":11,"align":"right"},{"id":"customer","type":"field","x":20,"y":65,"w":98,"h":7,"label":"客户名称：","field":"partner.name","fontSize":11,"align":"left"},{"id":"supplier","type":"field","x":120,"y":65,"w":70,"h":7,"label":"供应商：","field":"company.name","fontSize":11,"align":"left"},{"id":"partner-phone","type":"field","x":20,"y":73,"w":98,"h":7,"label":"电话：","field":"partner.phone","fontSize":11,"align":"left"},{"id":"company-phone","type":"field","x":120,"y":73,"w":70,"h":7,"label":"电话：","field":"company.phone","fontSize":11,"align":"left"},{"id":"items","type":"table","x":20,"y":90,"w":170,"h":60,"headerHeight":10,"rowHeight":10,"fontSize":9,"headerBold":true,"border":true,"columns":[{"title":"序号","field":"item.seq","width":10,"align":"center"},{"title":"送货日期","field":"item.bizDateText","width":17,"align":"center"},{"title":"销售送货单号","field":"item.sourceNo","width":24,"align":"left"},{"title":"客户订单号","field":"item.partnerOrderNo","width":23,"align":"left"},{"title":"型号","field":"item.partNo","width":27,"align":"left"},{"title":"数量","field":"item.quantity","width":15,"align":"right"},{"title":"单位","field":"item.unit","width":9,"align":"center"},{"title":"单价","field":"item.unitPrice","width":13,"align":"right"},{"title":"金额","field":"item.amountGross","width":22,"align":"right"},{"title":"备注","field":"item.remark","width":10,"align":"left"}],"footer":[{"text":"合计数量：","span":5,"align":"right"},{"field":"totals.totalQuantity","span":1,"align":"center"},{"text":"对账金额","span":2,"align":"center"},{"field":"totals.totalGross","span":1,"align":"right"},{"text":"","span":1,"align":"left"}]},{"id":"currency","type":"text","x":20,"y":151,"w":170,"h":8,"text":"币　　别：{{header.currencyLabel}}","fontSize":11,"align":"center"},{"id":"note-1","type":"text","x":20,"y":168,"w":170,"h":6,"text":"1.以上对账明细,请贵司尽快核对,并签字盖章确认后回传我司。","fontSize":10,"align":"left"},{"id":"note-2","type":"text","x":20,"y":175,"w":170,"h":6,"text":"2.若有任何疑问,请于收到本对账单之日起一周内提出,逾期视为接受并认可本对账单全部内容。","fontSize":10,"align":"left"},{"id":"signature","type":"text","x":108,"y":200,"w":82,"h":7,"text":"客户确定（请签名盖公章）：","fontSize":11,"align":"left"},{"id":"signature-date","type":"text","x":108,"y":208,"w":82,"h":7,"text":"日期：","fontSize":11,"align":"left"}]}', 1, 1, 0
    WHERE NOT EXISTS (
      SELECT 1 FROM `fin_statement_template`
      WHERE `partner_id` = v_customer_id AND `direction` = 'AR'
        AND `doc_type` = 'STATEMENT' AND `format` = 'PDF' AND `deleted` = 0
    );
  END IF;

  -- 4. 勤泰：客户专属 XLSX 对账单模板
  SELECT `id` INTO v_customer_id
  FROM `customer`
  WHERE `name` LIKE '%勤泰%'
  ORDER BY `id` LIMIT 1;

  IF v_customer_id IS NOT NULL THEN
    INSERT INTO `fin_statement_template`
      (`direction`, `doc_type`, `partner_id`, `format`, `name`, `version`, `file_key`, `file_name`, `layout_json`, `is_default`, `enabled`, `deleted`)
    SELECT 'AR', 'STATEMENT', v_customer_id, 'XLSX', '深圳勤泰对账单', 1,
           'classpath:statement-templates/qintai-AR-202611.xlsx', 'qintai-AR-202611.xlsx',
           NULL, 1, 1, 0
    WHERE NOT EXISTS (
      SELECT 1 FROM `fin_statement_template`
      WHERE `partner_id` = v_customer_id AND `direction` = 'AR'
        AND `doc_type` = 'STATEMENT' AND `format` = 'XLSX' AND `deleted` = 0
    );
  END IF;
END$$

DELIMITER ;

CALL `glw_migrate_20261212_customer_landline`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261212_customer_landline`;

-- 结果检查
SHOW COLUMNS FROM `customer` LIKE 'landline';
SELECT `id`, `name`, `landline` FROM `customer` WHERE `name` LIKE '%勤泰%' OR `name` LIKE '%铭泰%';
SELECT `id`, `direction`, `doc_type`, `partner_id`, `format`, `name`, `file_key`, `enabled`
FROM `fin_statement_template`
WHERE `doc_type` = 'STATEMENT' AND `partner_id` <> 0
ORDER BY `partner_id`, `format`;
