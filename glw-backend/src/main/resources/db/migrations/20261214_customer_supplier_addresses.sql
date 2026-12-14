-- 2026-12-14 客户收货地址 / 供应商发货地址
--
-- 本次改动：
--   1. customer 新增 delivery_addresses（客户收货地址列表，JSON 数组）；
--   2. supplier 新增 shipping_addresses（供应商发货地址列表，JSON 数组）；
--   3. 原 address 语义改为办公地址，仅注释调整，不影响数据。
--
-- JSON 结构（数组元素）：
--   [{"address":"深圳市南山区……","default":true}, {"address":"东莞市……","default":false}]
--
-- 执行前：
--   1. 必须备份数据库；
--   2. 在项目实际使用的库执行（默认 glw）；
--   3. 使用支持 DELIMITER 的 mysql 客户端，并指定 utf8mb4：
--      mysql --default-character-set=utf8mb4 -uroot -p glw < 本文件
--   4. 本脚本可重复执行：已存在的列会自动跳过；
--   5. 不要用 glw.sql / full_data.sql 代替本脚本。

USE `glw`;

DELIMITER $$

DROP PROCEDURE IF EXISTS `glw_migrate_20261214_addresses`$$
CREATE PROCEDURE `glw_migrate_20261214_addresses`()
BEGIN
  DECLARE v_exists INT DEFAULT 0;

  -- 1. customer.delivery_addresses
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'delivery_addresses';
  IF v_exists = 0 THEN
    ALTER TABLE `customer`
      ADD COLUMN `delivery_addresses` varchar(2000) NULL DEFAULT NULL
        COMMENT '客户收货地址列表（JSON）' AFTER `address`;
  END IF;

  -- 2. supplier.shipping_addresses
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier' AND COLUMN_NAME = 'shipping_addresses';
  IF v_exists = 0 THEN
    ALTER TABLE `supplier`
      ADD COLUMN `shipping_addresses` varchar(2000) NULL DEFAULT NULL
        COMMENT '供应商发货地址列表（JSON）' AFTER `address`;
  END IF;

  -- 3. 办公地址注释同步（MySQL 8 支持修改列注释，保留原类型）
  ALTER TABLE `customer`
    MODIFY COLUMN `address` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
      NULL DEFAULT NULL COMMENT '客户办公地址';
  ALTER TABLE `supplier`
    MODIFY COLUMN `address` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
      NULL DEFAULT NULL COMMENT '供应商办公地址';
END$$

DELIMITER ;

CALL `glw_migrate_20261214_addresses`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261214_addresses`;

-- 结果检查
SHOW FULL COLUMNS FROM `customer` WHERE Field IN ('address', 'delivery_addresses');
SHOW FULL COLUMNS FROM `supplier` WHERE Field IN ('address', 'shipping_addresses');
