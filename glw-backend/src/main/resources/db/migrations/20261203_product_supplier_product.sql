-- 2026-12-03 产品主数据与供应商商品关系迁移
--
-- 适用版本：尚未包含 supplier_product 表、product 仍带 supplier_id 的旧库。
-- 执行前：
--   1. 必须备份数据库；
--   2. 在项目实际使用的库执行（默认 glw）；
--   3. 使用支持 DELIMITER 的 mysql 客户端执行；
--   4. 本脚本可重复执行：已存在的列、索引、表会自动跳过；
--   5. 不要用 glw.sql / full_data.sql 代替本脚本。
--
-- 示例：
--   docker exec -i mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" glw' \
--     < glw-backend/src/main/resources/db/migrations/20261203_product_supplier_product.sql

USE `glw`;

DELIMITER $$

DROP PROCEDURE IF EXISTS `glw_migrate_20261203_product_supplier`$$
CREATE PROCEDURE `glw_migrate_20261203_product_supplier`()
BEGIN
  DECLARE v_exists INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;

  -- 1. 供应商商品关系表
  CREATE TABLE IF NOT EXISTS `supplier_product` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `supplier_id` bigint NOT NULL COMMENT '供应商id',
    `product_id` bigint NOT NULL COMMENT '产品id',
    `supplier_part_no` varchar(64) NULL DEFAULT NULL COMMENT '供应商料号',
    `is_primary` tinyint NOT NULL DEFAULT 0 COMMENT '是否主供应商',
    `version` int NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `created_by` bigint NULL DEFAULT NULL COMMENT '创建人',
    `updated_by` bigint NULL DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`) USING BTREE,
    UNIQUE KEY `uk_supplier_product` (`supplier_id`, `product_id`) USING BTREE,
    KEY `idx_supplier_product_product_id` (`product_id`) USING BTREE
  ) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '供应商商品供货关系表';

  -- 2. product.description
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'description';
  IF v_exists = 0 THEN
    ALTER TABLE `product`
      ADD COLUMN `description` varchar(500) NULL DEFAULT NULL COMMENT '产品描述' AFTER `package_type`;
  END IF;

  -- 3. product.mpq
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'mpq';
  IF v_exists = 0 THEN
    ALTER TABLE `product`
      ADD COLUMN `mpq` int NULL DEFAULT NULL COMMENT '默认最小包装数量（基本单位）' AFTER `description`;
  END IF;

  -- 4. 把旧 product.supplier_id 迁移为 supplier_product 供货关系
  --    先迁数据，再删列，避免丢失供货来源。
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'supplier_id';
  IF v_exists > 0 THEN
    INSERT INTO `supplier_product` (`supplier_id`, `product_id`, `is_primary`, `version`)
    SELECT p.`supplier_id`, p.`id`, 1, 0
    FROM `product` p
    WHERE p.`supplier_id` IS NOT NULL
      AND NOT EXISTS (
        SELECT 1 FROM `supplier_product` sp
        WHERE sp.`supplier_id` = p.`supplier_id` AND sp.`product_id` = p.`id`
      );
  END IF;

  -- 5. 删除旧 supplier_id 索引和列
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'idx_product_supplier_id';
  IF v_exists > 0 THEN
    ALTER TABLE `product` DROP INDEX `idx_product_supplier_id`;
  END IF;

  SELECT COUNT(*) INTO v_exists
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'supplier_id';
  IF v_exists > 0 THEN
    ALTER TABLE `product` DROP COLUMN `supplier_id`;
  END IF;

  -- 6. 收紧型号/封装非空约束；有 NULL 时先报错，不静默改数据
  SELECT COUNT(*) INTO v_bad
  FROM `product`
  WHERE `part_no` IS NULL OR `package_type` IS NULL;
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '迁移中止：product 存在 part_no 或 package_type 为 NULL 的记录，请先补全后再执行';
  END IF;

  ALTER TABLE `product`
    MODIFY COLUMN `part_no` varchar(64) NOT NULL COMMENT '型号',
    MODIFY COLUMN `package_type` varchar(64) NOT NULL DEFAULT '' COMMENT '封装';

  -- 7. 产品主数据唯一键
  SELECT COUNT(*) INTO v_exists
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'uk_product_master';
  IF v_exists = 0 THEN
    SELECT COUNT(*) INTO v_bad
    FROM (
      SELECT 1
      FROM `product`
      GROUP BY `brand_id`, `part_no`, `package_type`
      HAVING COUNT(*) > 1
    ) duplicated;
    IF v_bad > 0 THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '迁移中止：product 存在重复的 brand_id + part_no + package_type 组合，请先合并后再执行';
    END IF;

    ALTER TABLE `product`
      ADD UNIQUE KEY `uk_product_master` (`brand_id`, `part_no`, `package_type`);
  END IF;
END$$

DELIMITER ;

CALL `glw_migrate_20261203_product_supplier`();
DROP PROCEDURE IF EXISTS `glw_migrate_20261203_product_supplier`;

-- 迁移结果检查
SELECT COUNT(*) AS supplier_product_rows FROM `supplier_product`;
SHOW COLUMNS FROM `product`;
SHOW INDEX FROM `product` WHERE Key_name = 'uk_product_master';

-- 可选：如果生产库供应商 id=1 确实是深圳中盛昌，并且当前联系人/地址为空，
-- 可手工补全合同抬头信息。执行前请确认 id 和真实数据，避免覆盖。
-- UPDATE `supplier`
-- SET `name` = '深圳市中盛昌电子有限公司',
--     `short_name` = '深圳中盛昌',
--     `contact` = '梁亚玲',
--     `contact_phone` = '1361286647',
--     `address` = '深圳市南山区粤海街道中电长城大厦南塔14F'
-- WHERE `id` = 1;
