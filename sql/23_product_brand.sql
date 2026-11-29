-- 需求5：商品品牌字段
-- 说明：脚本可重复执行；已存在的列/索引会被跳过。

USE simlect_product;

-- 1. brand
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND COLUMN_NAME = 'brand'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE product_info ADD COLUMN brand VARCHAR(64) NULL COMMENT ''品牌''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. brand_status
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND COLUMN_NAME = 'brand_status'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE product_info ADD COLUMN brand_status TINYINT NOT NULL DEFAULT 0 COMMENT ''0未设置 1待复核 2已通过 3已驳回''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. indexes
SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND INDEX_NAME = 'idx_product_brand_status'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_product_brand_status ON product_info (brand_status)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'product_info'
      AND INDEX_NAME = 'idx_product_brand'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_product_brand ON product_info (brand)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
