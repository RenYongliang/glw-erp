-- 2026-12-14 样品入库
--
-- 本次改动：
--   1. inbound_order 的 supplier_id / supplier_name 允许为空；
--      样品入库不关联采购单，也就没有供应商；
--   2. inbound_type 增加 SAMPLE（样品入库）类型，样品入库成本固定为 0；
--   3. 同步更新字段注释。
--
-- 执行前：
--   1. 必须备份数据库；
--   2. 在项目实际使用的库执行（默认 glw）；
--   3. 使用支持 DELIMITER 的 mysql 客户端，并指定 utf8mb4：
--      mysql --default-character-set=utf8mb4 -uroot -p glw < 本文件
--   4. 本脚本可重复执行：已经调整过的列会自动跳过；
--   5. 不要用 glw.sql / full_data.sql 代替本脚本。

USE `glw`;

DELIMITER $$

DROP PROCEDURE IF EXISTS `glw_migrate_20261214_inbound_sample`$$
CREATE PROCEDURE `glw_migrate_20261214_inbound_sample`()
BEGIN
  DECLARE v_nullable VARCHAR(3) DEFAULT NULL;

  SELECT IS_NULLABLE INTO v_nullable
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'inbound_order'
    AND COLUMN_NAME = 'supplier_name';
  IF v_nullable = 'NO' THEN
    ALTER TABLE `inbound_order`
      MODIFY COLUMN `supplier_id` bigint(0) NULL DEFAULT NULL COMMENT '供应商id；样品入库为空',
      MODIFY COLUMN `supplier_name` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '供应商名称；样品入库为空';
  END IF;

  ALTER TABLE `inbound_order`
    MODIFY COLUMN `inbound_type` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'PURCHASE' COMMENT '入库类型, PURCHASE:采购入库, SAMPLE:样品入库';
END$$

DELIMITER ;

CALL `glw_migrate_20261214_inbound_sample`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261214_inbound_sample`;

-- 结果检查
SHOW FULL COLUMNS FROM `inbound_order` WHERE Field IN ('supplier_id', 'supplier_name', 'inbound_type');
