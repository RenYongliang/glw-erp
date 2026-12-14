-- 2026-12-14 客户产品背景
--
-- 本次改动：
--   1. customer 新增 product_background（客户产品背景，长文本）；
--   2. 客户详情里放在办公地址之前，供销售跟进时参考客户的主要产品/行业方向。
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

DROP PROCEDURE IF EXISTS `glw_migrate_20261214_product_background`$$
CREATE PROCEDURE `glw_migrate_20261214_product_background`()
BEGIN
  DECLARE v_exists INT DEFAULT 0;

  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'product_background';
  IF v_exists = 0 THEN
    ALTER TABLE `customer`
      ADD COLUMN `product_background` varchar(2000) NULL DEFAULT NULL
        COMMENT '客户产品背景' AFTER `category`;
  END IF;
END$$

DELIMITER ;

CALL `glw_migrate_20261214_product_background`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261214_product_background`;

-- 结果检查
SHOW FULL COLUMNS FROM `customer` WHERE Field = 'product_background';
