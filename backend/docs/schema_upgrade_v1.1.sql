-- ============================================================
-- 极度康复随访管理系统 · 增量升级脚本（v1.1）
-- 数据库：rehab_followup_system
-- 策略：保留现有 12 张表结构，仅补缺失字段 + 新建 8 张表
-- 幂等：字段/索引不存在才添加，可重复安全执行
-- ============================================================

USE rehab_followup_system;

-- ============================================================
-- 一、补齐现有表的缺失字段（幂等）
-- ============================================================

-- 存储过程：若字段不存在则 ADD COLUMN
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

-- 存储过程：若索引不存在则 ADD INDEX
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

-- 1. departments 补 hospital_id（多医院场景必需）
CALL add_column_if_not_exists('departments', 'hospital_id',
  'hospital_id BIGINT NULL COMMENT ''hospital id'' AFTER id');
CALL add_index_if_not_exists('departments', 'idx_hospital', 'hospital_id');

-- 2. patients 补 hospital_id（数据归属，防飞单核心）
CALL add_column_if_not_exists('patients', 'hospital_id',
  'hospital_id BIGINT NULL COMMENT ''hospital id'' AFTER user_id');
CALL add_index_if_not_exists('patients', 'idx_hospital', 'hospital_id');

-- 2.1 patients 补 real_name / phone（患者档案基础信息，v1.2 修复）
CALL add_column_if_not_exists('patients', 'real_name',
  'real_name VARCHAR(64) NULL COMMENT ''patient name'' AFTER medical_record_no');
CALL add_column_if_not_exists('patients', 'phone',
  'phone VARCHAR(32) NULL COMMENT ''phone'' AFTER real_name');
CALL add_index_if_not_exists('patients', 'idx_phone', 'phone');

-- 2.2 patients.user_id 允许为空（专员可录入无账号患者，v1.2 修复；MODIFY 本身幂等）
ALTER TABLE patients MODIFY COLUMN user_id BIGINT NULL COMMENT 'linked user id';

-- 3. followup_records 补 hospital_id + template_id
CALL add_column_if_not_exists('followup_records', 'hospital_id',
  'hospital_id BIGINT NULL COMMENT ''hospital id'' AFTER doctor_id');
CALL add_column_if_not_exists('followup_records', 'template_id',
  'template_id BIGINT NULL COMMENT ''template id'' AFTER hospital_id');
CALL add_index_if_not_exists('followup_records', 'idx_hospital', 'hospital_id');
CALL add_index_if_not_exists('followup_records', 'idx_template', 'template_id');

-- 清理存储过程
DROP PROCEDURE IF EXISTS add_column_if_not_exists;
DROP PROCEDURE IF EXISTS add_index_if_not_exists;

-- ============================================================
-- 二、新建 8 张表
-- ============================================================

-- 1. hospitals（医院/机构）
CREATE TABLE IF NOT EXISTS hospitals (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_name VARCHAR(128) NOT NULL COMMENT '医院/机构名称',
  region_code   VARCHAR(32)  COMMENT '区域编码',
  address       VARCHAR(255) COMMENT '地址',
  contact_name  VARCHAR(64)  COMMENT '联系人',
  contact_phone VARCHAR(32)  COMMENT '联系电话',
  status        TINYINT DEFAULT 1 COMMENT '1-启用 0-停用',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_region (region_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医院/机构';

-- 2. scales（量表定义）
CREATE TABLE IF NOT EXISTS scales (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  scale_name    VARCHAR(128) NOT NULL COMMENT '量表名称',
  scale_code    VARCHAR(32)  COMMENT '量表编码',
  scale_type    TINYINT COMMENT '1-焦虑 2-抑郁 3-依从性 4-生活质量 5-自定义',
  question_json JSON COMMENT '题目+选项JSON',
  score_rule    VARCHAR(512) COMMENT '计分规则',
  status        TINYINT DEFAULT 1 COMMENT '1-启用 0-停用',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表定义';

-- 3. scale_records（量表评测记录）
CREATE TABLE IF NOT EXISTS scale_records (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id    BIGINT NOT NULL,
  scale_id      BIGINT NOT NULL,
  consultant_id BIGINT COMMENT '评估顾问',
  total_score   DECIMAL(8,2) COMMENT '总分',
  result_level  VARCHAR(32) COMMENT '结果分级',
  answer_json   JSON COMMENT '逐题答案JSON',
  assess_date   DATETIME,
  remark        VARCHAR(255),
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_patient (patient_id),
  KEY idx_scale (scale_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表评测记录';

-- 4. schedules（排班）
CREATE TABLE IF NOT EXISTS schedules (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT NOT NULL COMMENT '医生/顾问',
  schedule_date DATE NOT NULL,
  shift_type    TINYINT COMMENT '1-早班 2-中班 3-晚班 4-全天',
  hospital_id   BIGINT COMMENT '排班医院',
  status        TINYINT DEFAULT 1 COMMENT '1-生效 0-取消',
  remark        VARCHAR(255),
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_user_date (user_id, schedule_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='排班';

-- 5. alert_records（预警记录）
CREATE TABLE IF NOT EXISTS alert_records (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  alert_type     TINYINT COMMENT '1-流失预警 2-集中空档预警 3-异常指标',
  patient_id     BIGINT COMMENT '关联患者',
  consultant_id  BIGINT COMMENT '关联顾问',
  alert_content  VARCHAR(512) COMMENT '预警内容',
  alert_level    TINYINT DEFAULT 1 COMMENT '1-普通 2-重要 3-紧急',
  handle_status  TINYINT DEFAULT 0 COMMENT '0-未处理 1-已处理',
  handle_user_id BIGINT COMMENT '处理人',
  handle_time    DATETIME,
  handle_remark  VARCHAR(255),
  create_time    DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_type_status (alert_type, handle_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预警记录';

-- 6. blacklist（飞单黑名单）
CREATE TABLE IF NOT EXISTS blacklist (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  target_type   TINYINT COMMENT '1-手机号 2-身份证 3-微信openid 4-姓名',
  target_value  VARCHAR(128) NOT NULL COMMENT '黑名单值',
  reason        VARCHAR(255) COMMENT '拉黑原因',
  operator_id   BIGINT COMMENT '操作人',
  status        TINYINT DEFAULT 1 COMMENT '1-生效 0-解除',
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_target (target_type, target_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='飞单黑名单';

-- 7. notifications（消息推送记录）
CREATE TABLE IF NOT EXISTS notifications (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT COMMENT '接收人',
  msg_type      TINYINT COMMENT '1-订阅消息 2-短信 3-站内信',
  title         VARCHAR(128),
  content       VARCHAR(512),
  biz_type      VARCHAR(32) COMMENT '业务类型',
  biz_id        BIGINT COMMENT '业务ID',
  send_status   TINYINT DEFAULT 0 COMMENT '0-待发送 1-已发送 2-失败',
  send_time     DATETIME,
  fail_reason   VARCHAR(255),
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user (user_id),
  KEY idx_status (send_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息推送记录';

-- 8. dictionaries（数据字典）
CREATE TABLE IF NOT EXISTS dictionaries (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  dict_type     VARCHAR(64) COMMENT '字典类型',
  dict_label    VARCHAR(128) COMMENT '显示名',
  dict_value    VARCHAR(64) COMMENT '值',
  sort          INT DEFAULT 0,
  status        TINYINT DEFAULT 1,
  remark        VARCHAR(255),
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_type (dict_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据字典';
