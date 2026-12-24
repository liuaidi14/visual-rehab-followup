-- ============================================================
-- 极度康复随访管理系统 · 数据库初始化脚本
-- 数据库：rehab_followup_system
-- 环境：MySQL 8.0 / InnoDB / utf8mb4
-- ============================================================

CREATE DATABASE IF NOT EXISTS rehab_followup_system
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_general_ci;

USE rehab_followup_system;

-- ------------------------------------------------------------
-- 1. 医院/机构
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS hospitals (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  hospital_name VARCHAR(128) NOT NULL COMMENT '医院/机构名称',
  region_code   VARCHAR(32)  COMMENT '区域编码',
  address       VARCHAR(255) COMMENT '地址',
  contact_name  VARCHAR(64)  COMMENT '联系人',
  contact_phone VARCHAR(32)  COMMENT '联系电话',
  status        TINYINT DEFAULT 1 COMMENT '1-启用 0-停用',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_region (region_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医院/机构';

-- ------------------------------------------------------------
-- 2. 科室（树形）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS departments (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  parent_id     BIGINT DEFAULT 0 COMMENT '上级科室ID，0为根',
  hospital_id   BIGINT NOT NULL COMMENT '所属医院ID',
  dept_name     VARCHAR(128) NOT NULL,
  dept_type     TINYINT COMMENT '1-精神科 2-康复科 3-其他',
  status        TINYINT DEFAULT 1,
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_hospital (hospital_id),
  KEY idx_parent (parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='科室';

-- ------------------------------------------------------------
-- 3. 随访小组
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS teams (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  team_name     VARCHAR(128) NOT NULL,
  leader_id     BIGINT COMMENT '组长 user_id',
  department_id BIGINT COMMENT '所属科室',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='随访小组';

-- ------------------------------------------------------------
-- 4. 用户（1-患者 2-随访顾问 3-医生 4-管理员）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  username       VARCHAR(64)  COMMENT '登录名',
  password       VARCHAR(128) COMMENT '密码（BCrypt）',
  phone          VARCHAR(32)  COMMENT '手机号',
  wechat_openid  VARCHAR(64)  COMMENT '微信openid',
  real_name      VARCHAR(64)  COMMENT '真实姓名',
  gender         TINYINT      COMMENT '1-男 2-女',
  avatar_url     VARCHAR(255),
  role           TINYINT NOT NULL COMMENT '1-患者 2-随访顾问 3-医生 4-管理员',
  hospital_id    BIGINT COMMENT '所属医院',
  department_id  BIGINT COMMENT '所属科室',
  team_id        BIGINT COMMENT '所属小组',
  employee_no    VARCHAR(64) COMMENT '工号',
  account_status TINYINT DEFAULT 1 COMMENT '0-禁用 1-正常 2-离职',
  last_login_time DATETIME,
  remark         VARCHAR(255),
  deleted        TINYINT DEFAULT 0,
  create_time    DATETIME,
  update_time    DATETIME,
  UNIQUE KEY uk_phone (phone),
  UNIQUE KEY uk_openid (wechat_openid),
  KEY idx_hospital (hospital_id),
  KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- ------------------------------------------------------------
-- 5. 患者档案
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patients (
  id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id            BIGINT COMMENT '关联users',
  hospital_id        BIGINT NOT NULL COMMENT '归属医院',
  medical_record_no  VARCHAR(64) COMMENT '病历号',
  real_name          VARCHAR(64) COMMENT '姓名',
  phone              VARCHAR(32) COMMENT '手机号（明文，接口脱敏）',
  birth_date         DATE,
  id_card_no         VARCHAR(32) COMMENT '身份证号',
  primary_disease    VARCHAR(128) COMMENT '主诊断',
  secondary_disease  VARCHAR(128) COMMENT '次诊断',
  current_doctor_id      BIGINT COMMENT '当前责任医生',
  current_consultant_id  BIGINT COMMENT '当前随访顾问',
  belong_status      TINYINT COMMENT '1-归属公司 2-归属医生 3-归属顾问',
  followup_status    TINYINT COMMENT '1-待随访 2-随访中 3-已随访 4-流失预警 5-已流失',
  followup_compliance TINYINT COMMENT '依从性 1-5分',
  next_followup_date DATE COMMENT '下次随访日期',
  source             VARCHAR(64) COMMENT '患者来源',
  status             TINYINT DEFAULT 0 COMMENT '0-正常 1-流失预警 2-已流失 3-已结案',
  remark             VARCHAR(255),
  deleted            TINYINT DEFAULT 0,
  create_time        DATETIME,
  update_time        DATETIME,
  KEY idx_hospital (hospital_id),
  KEY idx_consultant (current_consultant_id),
  KEY idx_doctor (current_doctor_id),
  KEY idx_followup_status (followup_status),
  KEY idx_next_date (next_followup_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='患者档案';

-- ------------------------------------------------------------
-- 6. 病历
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS medical_records (
  id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id         BIGINT NOT NULL,
  doctor_id          BIGINT COMMENT '接诊医生',
  visit_date         DATETIME,
  diagnosis          VARCHAR(512) COMMENT '诊断',
  prescription       VARCHAR(512) COMMENT '处方/用药',
  visual_acuity_left  DECIMAL(5,2),
  visual_acuity_right DECIMAL(5,2),
  intraocular_pressure VARCHAR(64),
  image_urls         TEXT COMMENT '影像JSON数组',
  notes              VARCHAR(512),
  status             TINYINT COMMENT '1-治疗中 2-已康复/结案',
  deleted            TINYINT DEFAULT 0,
  create_time        DATETIME,
  update_time        DATETIME,
  KEY idx_patient (patient_id),
  KEY idx_doctor (doctor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='病历';

-- ------------------------------------------------------------
-- 7. 随访模板
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS followup_templates (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  template_name VARCHAR(128) NOT NULL,
  template_type TINYINT COMMENT '1-术后康复 2-常规复查 3-专项科研',
  content_json  TEXT COMMENT '题目配置JSON',
  status        TINYINT DEFAULT 1 COMMENT '1-启用 0-停用',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='随访模板';

-- ------------------------------------------------------------
-- 8. 随访计划
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS followup_plans (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id          BIGINT NOT NULL,
  consultant_id       BIGINT COMMENT '负责顾问',
  next_followup_date  DATE,
  followup_frequency  VARCHAR(32) COMMENT '随访频率',
  plan_status         TINYINT COMMENT '1-待执行 2-执行中 3-已完成 4-已失效',
  remind_time         DATETIME COMMENT '提醒时间',
  deleted             TINYINT DEFAULT 0,
  create_time         DATETIME,
  update_time         DATETIME,
  KEY idx_patient (patient_id),
  KEY idx_next_date (next_followup_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='随访计划';

-- ------------------------------------------------------------
-- 9. 随访记录
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS followup_records (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id        BIGINT NOT NULL,
  consultant_id     BIGINT COMMENT '随访顾问',
  doctor_id         BIGINT COMMENT '关联医生',
  hospital_id       BIGINT COMMENT '数据归属医院',
  template_id       BIGINT COMMENT '使用模板',
  followup_type     TINYINT COMMENT '1-微信 2-电话 3-现场',
  followup_date     DATETIME,
  content_summary   VARCHAR(512) COMMENT '内容摘要',
  audio_url         VARCHAR(255) COMMENT '录音OSS地址',
  symptom_text      TEXT COMMENT '语音转文字',
  compliance_score  TINYINT COMMENT '依从性 1-5分',
  is_abnormal       TINYINT DEFAULT 0 COMMENT '0-无 1-有',
  next_followup_date DATE,
  remark            VARCHAR(255),
  deleted           TINYINT DEFAULT 0,
  create_time       DATETIME,
  update_time       DATETIME,
  KEY idx_patient (patient_id),
  KEY idx_consultant (consultant_id),
  KEY idx_date (followup_date),
  KEY idx_hospital (hospital_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='随访记录';

-- ------------------------------------------------------------
-- 10. 随访明细（逐题）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS followup_details (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  record_id        BIGINT NOT NULL COMMENT '随访记录ID',
  patient_id       BIGINT,
  question_item    VARCHAR(255) COMMENT '模板题目',
  answer_content   VARCHAR(1024) COMMENT '回答内容',
  answer_score     TINYINT COMMENT '评分 1-5',
  operation_source TINYINT COMMENT '1-微信 2-电话 3-现场',
  create_time      DATETIME,
  KEY idx_record (record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='随访明细';

-- ------------------------------------------------------------
-- 11. 医患关系变更历史
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patient_doctors (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id    BIGINT NOT NULL,
  before_user_id BIGINT COMMENT '变更前责任人',
  after_user_id  BIGINT COMMENT '变更后责任人',
  change_type   TINYINT COMMENT '1-分配 2-离职转移 3-抢单',
  change_reason VARCHAR(255),
  operator_id   BIGINT COMMENT '操作人',
  create_time   DATETIME,
  KEY idx_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医患关系变更历史';

-- ------------------------------------------------------------
-- 12. 量表定义
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS scales (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  scale_name    VARCHAR(128) NOT NULL COMMENT '量表名称',
  scale_code    VARCHAR(32) COMMENT '量表编码',
  scale_type    TINYINT COMMENT '1-焦虑 2-抑郁 3-依从性 4-生活质量 5-自定义',
  question_json TEXT COMMENT '题目+选项JSON',
  score_rule    VARCHAR(512) COMMENT '计分规则',
  status        TINYINT DEFAULT 1 COMMENT '1-启用 0-停用',
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表定义';

-- ------------------------------------------------------------
-- 13. 量表评测记录
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS scale_records (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id    BIGINT NOT NULL,
  scale_id      BIGINT NOT NULL,
  consultant_id BIGINT COMMENT '评估顾问',
  total_score   DECIMAL(8,2) COMMENT '总分',
  result_level  VARCHAR(32) COMMENT '结果分级',
  answer_json   TEXT COMMENT '逐题答案JSON',
  assess_date   DATETIME,
  remark        VARCHAR(255),
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_patient (patient_id),
  KEY idx_scale (scale_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表评测记录';

-- ------------------------------------------------------------
-- 14. 排班
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS schedules (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT NOT NULL COMMENT '医生/顾问',
  schedule_date DATE NOT NULL,
  shift_type    TINYINT COMMENT '1-早班 2-中班 3-晚班 4-全天',
  hospital_id   BIGINT COMMENT '排班医院',
  status        TINYINT DEFAULT 1 COMMENT '1-生效 0-取消',
  remark        VARCHAR(255),
  deleted       TINYINT DEFAULT 0,
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_user_date (user_id, schedule_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='排班';

-- ------------------------------------------------------------
-- 15. 预警记录
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS alert_records (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  alert_type    TINYINT COMMENT '1-流失预警 2-集中空档预警 3-异常指标',
  patient_id    BIGINT COMMENT '关联患者',
  consultant_id BIGINT COMMENT '关联顾问',
  alert_content VARCHAR(512) COMMENT '预警内容',
  alert_level   TINYINT DEFAULT 1 COMMENT '1-普通 2-重要 3-紧急',
  handle_status TINYINT DEFAULT 0 COMMENT '0-未处理 1-已处理',
  handle_user_id BIGINT COMMENT '处理人',
  handle_time   DATETIME,
  handle_remark VARCHAR(255),
  create_time   DATETIME,
  KEY idx_type_status (alert_type, handle_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预警记录';

-- ------------------------------------------------------------
-- 16. 飞单黑名单
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS blacklist (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  target_type   TINYINT COMMENT '1-手机号 2-身份证 3-微信openid 4-姓名',
  target_value  VARCHAR(128) NOT NULL COMMENT '黑名单值',
  reason        VARCHAR(255) COMMENT '拉黑原因',
  operator_id   BIGINT COMMENT '操作人',
  status        TINYINT DEFAULT 1 COMMENT '1-生效 0-解除',
  create_time   DATETIME,
  update_time   DATETIME,
  UNIQUE KEY uk_target (target_type, target_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='飞单黑名单';

-- ------------------------------------------------------------
-- 17. 操作日志
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS operation_logs (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT,
  role_type     TINYINT COMMENT '1-患者 2-顾问 3-医生 4-管理员',
  module        VARCHAR(64),
  operation_type VARCHAR(64) COMMENT 'view_full_phone/export/change_owner',
  target_id     BIGINT,
  request_method VARCHAR(16),
  request_url   VARCHAR(255),
  ip_address    VARCHAR(64),
  user_agent    VARCHAR(255) COMMENT '设备指纹',
  before_data   TEXT COMMENT '变更前JSON',
  after_data    TEXT COMMENT '变更后JSON',
  operation_description VARCHAR(512),
  status        TINYINT COMMENT '1-成功 0-失败',
  create_time   DATETIME,
  KEY idx_user (user_id),
  KEY idx_type (operation_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志';

-- ------------------------------------------------------------
-- 18. 科研数据提取
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS research_datasets (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  doctor_id     BIGINT,
  extract_condition TEXT COMMENT '提取条件JSON',
  extract_status TINYINT COMMENT '1-待审批 2-已通过 3-已驳回',
  approver_id   BIGINT,
  approve_remark VARCHAR(255),
  download_url  VARCHAR(255) COMMENT 'OSS地址',
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_doctor (doctor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='科研数据提取';

-- ------------------------------------------------------------
-- 19. 消息推送记录
-- ------------------------------------------------------------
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
  create_time   DATETIME,
  KEY idx_user (user_id),
  KEY idx_status (send_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息推送记录';

-- ------------------------------------------------------------
-- 20. 数据字典
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS dictionaries (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  dict_type     VARCHAR(64) COMMENT '字典类型',
  dict_label    VARCHAR(128) COMMENT '显示名',
  dict_value    VARCHAR(64) COMMENT '值',
  sort          INT DEFAULT 0,
  status        TINYINT DEFAULT 1,
  remark        VARCHAR(255),
  create_time   DATETIME,
  update_time   DATETIME,
  KEY idx_type (dict_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据字典';
