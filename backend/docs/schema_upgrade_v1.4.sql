-- ============================================================
-- 视觉康复随访管理系统 · 增量升级脚本（v1.4）
-- 内容：
--   1. followup_records.completion_rate  —— 需求「训练完成度（百分比下拉）」
--   2. medical_records.record_type       —— 需求「病历上传：病历类型」
--   3. patients.closed_at / close_reason —— 结案动作，支撑「已结案」看板与集中结案预警
--   4. users.region_code                 —— 区域经理按区域查看数据的预留字段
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

CALL add_column_if_not_exists('followup_records', 'completion_rate',
  'completion_rate TINYINT NULL COMMENT ''训练完成度 0-100'' AFTER compliance_score');

CALL add_column_if_not_exists('medical_records', 'record_type',
  'record_type VARCHAR(32) NULL COMMENT ''病历类型：验光单/眼底照/诊断证明/训练记录/复查报告/其他'' AFTER visit_date');

CALL add_column_if_not_exists('patients', 'closed_at',
  'closed_at DATETIME NULL COMMENT ''结案时间'' AFTER status');
CALL add_column_if_not_exists('patients', 'close_reason',
  'close_reason VARCHAR(255) NULL COMMENT ''结案原因'' AFTER closed_at');

CALL add_column_if_not_exists('users', 'region_code',
  'region_code VARCHAR(12) NULL COMMENT ''区域经理管辖区域编码，前缀匹配 hospitals.region_code'' AFTER hospital_id');

DROP PROCEDURE IF EXISTS add_column_if_not_exists;

-- 历史随访记录：没有完成度时用依从性做一次估算，避免看板均值长期为 0
UPDATE followup_records
SET completion_rate = compliance_score * 20
WHERE completion_rate IS NULL AND compliance_score IS NOT NULL;

SELECT 'followup_records' AS tbl, COUNT(*) AS total,
       SUM(completion_rate IS NULL) AS missing_rate
FROM followup_records;
