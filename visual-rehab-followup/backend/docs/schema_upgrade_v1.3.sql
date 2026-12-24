-- ============================================================
-- 极度康复随访管理系统 · 增量升级脚本（v1.3）
-- 内容：AI 转人工跟进状态（顾问工作台待办闭环）
-- 幂等：字段不存在才添加，可重复安全执行
-- ============================================================

USE rehab_followup_system;

DROP PROCEDURE IF EXISTS add_column_if_not_exists;
DELIMITER $$
CREATE PROCEDURE add_column_if_not_exists(
  IN tbl VARCHAR(64),
  IN col VARCHAR(64),
  IN ddl TEXT
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col
  ) THEN
    SET @sql = CONCAT('ALTER TABLE ', tbl, ' ADD COLUMN ', ddl);
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

DROP PROCEDURE IF EXISTS add_index_if_not_exists;
DELIMITER $$
CREATE PROCEDURE add_index_if_not_exists(
  IN tbl VARCHAR(64),
  IN idx VARCHAR(64),
  IN col VARCHAR(64)
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND INDEX_NAME = idx
  ) THEN
    SET @sql = CONCAT('ALTER TABLE ', tbl, ' ADD KEY ', idx, ' (', col, ')');
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

-- 转人工后的跟进状态：0-待跟进，1-已跟进
CALL add_column_if_not_exists('ai_conversations', 'transfer_handle_status',
  'transfer_handle_status TINYINT NOT NULL DEFAULT 0 COMMENT ''0-pending 1-handled'' AFTER transfer_time');
CALL add_column_if_not_exists('ai_conversations', 'transfer_handle_user_id',
  'transfer_handle_user_id BIGINT NULL COMMENT '''' AFTER transfer_handle_status');
CALL add_column_if_not_exists('ai_conversations', 'transfer_handle_time',
  'transfer_handle_time DATETIME NULL COMMENT '''' AFTER transfer_handle_user_id');
CALL add_index_if_not_exists('ai_conversations', 'idx_transfer', 'transfer_handle_status');

DROP PROCEDURE IF EXISTS add_column_if_not_exists;
DROP PROCEDURE IF EXISTS add_index_if_not_exists;

-- 历史数据：已转人工且有过跟进记录的，默认视为待跟进，不做额外改动
SELECT 'ai_conversations' AS tbl, COUNT(*) AS total,
       SUM(transfer_handle_status = 0 AND status = 2) AS pending
FROM ai_conversations;
