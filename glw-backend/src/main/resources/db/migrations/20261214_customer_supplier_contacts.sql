-- 2026-12-14 客户/供应商多联系人
--
-- 本次改动：
--   1. customer 新增 contacts（联系人列表，JSON 数组）；
--   2. supplier 新增 contacts（联系人列表，JSON 数组）；
--   3. 已有 contact/contact_phone 回填为第一条联系人，保持列表不空。
--
-- JSON 结构（数组元素，default 标记默认联系人）：
--   [{"contact":"张三","phone":"13800000000","default":true},
--    {"contact":"李四","phone":"0755-12345678","default":false}]
--
-- 说明：contact / contact_phone 仍保留，作为默认联系人的快照，
--       对账单、单据等既有功能不受影响。
--
-- 执行前：
--   1. 必须备份数据库；
--   2. 在项目实际使用的库执行（默认 glw）；
--   3. 使用支持 DELIMITER 的 mysql 客户端，并指定 utf8mb4：
--      mysql --default-character-set=utf8mb4 -uroot -p glw < 本文件
--   4. 本脚本可重复执行：已存在的列会自动跳过，已回填的数据不会重复处理；
--   5. 不要用 glw.sql / full_data.sql 代替本脚本。

USE `glw`;

DELIMITER $$

DROP PROCEDURE IF EXISTS `glw_migrate_20261214_contacts`$$
CREATE PROCEDURE `glw_migrate_20261214_contacts`()
BEGIN
  DECLARE v_exists INT DEFAULT 0;

  -- 1. customer.contacts
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'contacts';
  IF v_exists = 0 THEN
    ALTER TABLE `customer`
      ADD COLUMN `contacts` varchar(2000) NULL DEFAULT NULL
        COMMENT '联系人列表（JSON）' AFTER `contact_phone`;
  END IF;

  -- 2. supplier.contacts
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'supplier' AND COLUMN_NAME = 'contacts';
  IF v_exists = 0 THEN
    ALTER TABLE `supplier`
      ADD COLUMN `contacts` varchar(2000) NULL DEFAULT NULL
        COMMENT '联系人列表（JSON）' AFTER `contact_phone`;
  END IF;

  -- 3. 回填：已有联系人作为列表第一条，并标记为默认
  UPDATE `customer`
  SET `contacts` = JSON_ARRAY(JSON_OBJECT(
        'contact', COALESCE(`contact`, ''),
        'phone', COALESCE(`contact_phone`, ''),
        'default', TRUE))
  WHERE `contacts` IS NULL
    AND ((`contact` IS NOT NULL AND `contact` <> '')
      OR (`contact_phone` IS NOT NULL AND `contact_phone` <> ''));

  UPDATE `supplier`
  SET `contacts` = JSON_ARRAY(JSON_OBJECT(
        'contact', COALESCE(`contact`, ''),
        'phone', COALESCE(`contact_phone`, ''),
        'default', TRUE))
  WHERE `contacts` IS NULL
    AND ((`contact` IS NOT NULL AND `contact` <> '')
      OR (`contact_phone` IS NOT NULL AND `contact_phone` <> ''));
END$$

DELIMITER ;

CALL `glw_migrate_20261214_contacts`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261214_contacts`;

-- 结果检查
SHOW COLUMNS FROM `customer` LIKE 'contacts';
SHOW COLUMNS FROM `supplier` LIKE 'contacts';
SELECT `id`, `name`, `contact`, `contact_phone`, `contacts` FROM `customer` ORDER BY `id` LIMIT 10;
SELECT `id`, `name`, `contact`, `contact_phone`, `contacts` FROM `supplier` ORDER BY `id` LIMIT 10;
