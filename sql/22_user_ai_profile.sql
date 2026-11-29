-- 需求2：用户 AI 画像
-- 说明：脚本可重复执行；已存在的列/索引会被跳过。

USE simlect_user;

-- 1. 浏览足迹增加浏览次数（存量数据初始化为 1）
SET @col_exists = (
    SELECT COUNT(1)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_browse_history'
      AND COLUMN_NAME = 'browse_count'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE user_browse_history ADD COLUMN browse_count INT NOT NULL DEFAULT 1 COMMENT ''浏览次数''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE user_browse_history SET browse_count = 1 WHERE browse_count IS NULL OR browse_count < 1;

-- 2. 用户 AI 画像表
CREATE TABLE IF NOT EXISTS user_ai_profile
(
    user_id           VARCHAR(32) NOT NULL COMMENT '用户ID' PRIMARY KEY,
    profile_json      JSON        NULL COMMENT '画像结构化 JSON（无 PII）',
    profile_text      VARCHAR(2000) NULL COMMENT '画像摘要文本，注入 Agent 上下文',
    version           INT         NOT NULL DEFAULT 1 COMMENT '画像版本号',
    source_hash       VARCHAR(64) NULL COMMENT '画像源数据哈希',
    model             VARCHAR(64) NULL COMMENT '生成画像使用的模型',
    last_refresh_time DATETIME    NULL COMMENT '最近刷新时间',
    update_time       DATETIME    NOT NULL COMMENT '更新时间'
) COMMENT '用户 AI 画像';

-- 3. 懒刷新查询索引（可重复执行）
SET @idx_exists = (
    SELECT COUNT(1)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_ai_profile'
      AND INDEX_NAME = 'idx_ai_profile_refresh'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_ai_profile_refresh ON user_ai_profile (last_refresh_time)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
