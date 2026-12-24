-- ============================================================
-- 视觉康复随访系统 · 增量升级脚本（v1.8）
-- 主题：Spring AI + pgvector 的 RAG 知识库 / 引用溯源 / 检索日志 /
--       反馈 / 可解释依从性风险评分 / 预警规则与干预闭环
--
-- 说明：
--   · MySQL 只放源文本、元数据、日志与业务表；向量在 PostgreSQL + pgvector
--     （表 kb_vector_store 由 Spring AI PgVectorStore 自动建表）。
--   · kb_documents / kb_chunks / ai_message_references 等知识库与日志表为物理删除，
--     不设 deleted 字段，避免与向量库同步时状态不一致。
--   · 幂等：表 CREATE TABLE IF NOT EXISTS；字段用 add_column_if_not_exists；
--     规则种子 INSERT IGNORE（按 rule_code 唯一）。可重复执行。
-- ============================================================

USE rehab_followup_system;

-- ------------------------------------------------------------
-- 0. 幂等工具存储过程
-- ------------------------------------------------------------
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
  IN cols VARCHAR(255)
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND INDEX_NAME = idx
  ) THEN
    SET @sql = CONCAT('ALTER TABLE ', tbl, ' ADD KEY ', idx, ' (', cols, ')');
    PREPARE stmt FROM @sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

-- ------------------------------------------------------------
-- 1. RAG 知识库源表（MySQL 侧）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS kb_documents (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  doc_code      VARCHAR(64)  NOT NULL COMMENT '文档编码：ATT4_QA_2021 / ATT4_TEXT_2021 / FAQ_PLATFORM_2025',
  title         VARCHAR(255) NOT NULL COMMENT '文档标题',
  source_org    VARCHAR(128) COMMENT '发布机构',
  source_url    VARCHAR(512) COMMENT '原文链接',
  publish_date  VARCHAR(32)  COMMENT '发布/整理日期',
  version       VARCHAR(32)  NOT NULL DEFAULT 'v1' COMMENT '文档版本',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1-生效 0-停用',
  chunk_count   INT          NOT NULL DEFAULT 0 COMMENT '当前 chunk 数',
  create_time   DATETIME,
  update_time   DATETIME,
  UNIQUE KEY uk_doc_code (doc_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RAG 知识库文档';

CREATE TABLE IF NOT EXISTS kb_chunks (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  doc_id           BIGINT       NOT NULL COMMENT 'kb_documents.id',
  chunk_no         INT          NOT NULL COMMENT '文档内序号（从 1 开始）',
  chunk_type       VARCHAR(16)  NOT NULL DEFAULT 'paragraph' COMMENT 'qa / paragraph',
  qa_code          VARCHAR(64)  COMMENT '评测与引用编号：N01.. / FAQ-01..',
  faq_id           BIGINT       NULL COMMENT '来源为平台 FAQ 时对应 ai_faqs.id',
  question         VARCHAR(512) NULL COMMENT 'qa 型 chunk 的标准问题',
  content          TEXT         NOT NULL COMMENT '送 embedding 与 prompt 的正文',
  evidence         VARCHAR(512) COMMENT '原文依据（附件4 原文摘句）',
  stage            VARCHAR(32)  COMMENT '新生儿期 / 婴儿期 / 幼儿期 / 学龄前期 / 通用 / 导语',
  age_range        VARCHAR(64)  COMMENT '原文月龄段描述',
  age_min_months   INT          NOT NULL DEFAULT 0 COMMENT '适用月龄下界',
  age_max_months   INT          NOT NULL DEFAULT 72 COMMENT '适用月龄上界',
  intent           VARCHAR(32)  COMMENT '意图分类',
  risk_hint        VARCHAR(32)  COMMENT '健康指导 / 需就医转诊',
  disease_tags     VARCHAR(128) COMMENT '逗号分隔：弱视,近视,斜视,先天性白内障,早产儿眼底',
  source_title     VARCHAR(255) COMMENT '引用展示用来源标题',
  source_url       VARCHAR(512),
  enabled          TINYINT      NOT NULL DEFAULT 1 COMMENT '1-参与检索 0-停用',
  vector_status    TINYINT      NOT NULL DEFAULT 0 COMMENT '0-未入向量库 1-已入向量库 2-待更新',
  create_time      DATETIME,
  update_time      DATETIME,
  KEY idx_doc_chunk (doc_id, chunk_no),
  KEY idx_qa_code (qa_code),
  KEY idx_faq_id (faq_id),
  KEY idx_enabled (enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RAG 知识块（源文本与元数据，向量在 pgvector）';

-- ------------------------------------------------------------
-- 2. 引用溯源 / 检索日志 / 用户反馈
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ai_message_references (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  message_id  BIGINT       NOT NULL COMMENT 'ai_messages.id',
  chunk_id    BIGINT       NULL COMMENT 'kb_chunks.id（关键词通道/降级可能为空）',
  cite_index  INT          NULL COMMENT '回复中的引用编号 [n]，未引用为空',
  score       DECIMAL(6,4) NULL COMMENT '最终检索分数/相似度',
  title       VARCHAR(255) NULL COMMENT '引用展示标题（标准问/片段首句）',
  source_title VARCHAR(255) NULL COMMENT '来源文档标题',
  snippet     VARCHAR(512) NULL COMMENT '引用片段摘要',
  cited       TINYINT      NOT NULL DEFAULT 0 COMMENT '1-模型实际引用 0-仅召回',
  origin      VARCHAR(16)  COMMENT 'dense / lexical / rewrite / rerank',
  create_time DATETIME,
  KEY idx_message (message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 回复的知识引用明细';

CREATE TABLE IF NOT EXISTS rag_query_logs (
  id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
  conversation_id     BIGINT       NULL,
  user_message_id     BIGINT       NULL,
  assistant_message_id BIGINT      NULL,
  query_text          VARCHAR(512) NOT NULL,
  rewritten_json      TEXT         NULL COMMENT '自适应改写的查询列表',
  mode                VARCHAR(24)  COMMENT 'dense / lexical / hybrid / hybrid_rewrite / full',
  dense_top_score     DECIMAL(6,4) NULL,
  final_top_score     DECIMAL(6,4) NULL,
  hit                 TINYINT      NOT NULL DEFAULT 0 COMMENT '1-命中并生成 0-拒答',
  refuse_reason       VARCHAR(32)  NULL COMMENT 'below_threshold / none / no_vector',
  candidates_json     TEXT         NULL COMMENT '候选：[{chunkId,code,score,origin,rank}]',
  embed_ms            INT          NULL,
  rewrite_ms          INT          NULL,
  retrieve_ms         INT          NULL,
  rerank_ms           INT          NULL,
  total_ms            INT          NULL,
  create_time         DATETIME     NOT NULL,
  KEY idx_hit_created (hit, create_time),
  KEY idx_created (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RAG 检索与拒答日志（评测/知识盲区运营）';

CREATE TABLE IF NOT EXISTS ai_answer_feedback (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  message_id  BIGINT       NOT NULL COMMENT 'ai_messages.id（助手消息）',
  user_id     BIGINT       NOT NULL COMMENT '反馈人 users.id',
  rating      TINYINT      NOT NULL COMMENT '1-有帮助 -1-没帮助',
  tags        VARCHAR(255) NULL COMMENT '如：答非所问/信息过时/不够具体/引用不对',
  remark      VARCHAR(512) NULL,
  create_time DATETIME     NOT NULL,
  UNIQUE KEY uniq_message_user (message_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 回答用户反馈';

-- ------------------------------------------------------------
-- 3. 依从性风险快照 / 预警规则 / 干预建议
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patient_risk_snapshots (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  patient_id   BIGINT       NOT NULL,
  score        INT          NOT NULL DEFAULT 0 COMMENT '0-100，越高风险越高',
  risk_level   TINYINT      NOT NULL DEFAULT 0 COMMENT '0-无风险 1-普通 2-重要 3-紧急',
  factors_json TEXT         NULL COMMENT '各因子原始值、权重、贡献',
  eval_date    DATE         NOT NULL,
  create_time  DATETIME     NOT NULL,
  UNIQUE KEY uniq_patient_date (patient_id, eval_date),
  KEY idx_eval_date (eval_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='依从性风险评分日快照';

CREATE TABLE IF NOT EXISTS alert_rules (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  rule_code     VARCHAR(48)  NOT NULL,
  rule_name     VARCHAR(96)  NOT NULL,
  alert_type    TINYINT      NOT NULL COMMENT '对应 alert_records.alert_type',
  alert_level   TINYINT      NOT NULL DEFAULT 2,
  params_json   TEXT         NOT NULL COMMENT '阈值/权重/切点（JSON）',
  basis_text    TEXT         NULL COMMENT '依据说明（业务口径/文献/待访谈校准）',
  basis_source  VARCHAR(255) NULL COMMENT '依据出处',
  enabled       TINYINT      NOT NULL DEFAULT 1,
  update_user_id BIGINT      NULL,
  update_time   DATETIME     NULL,
  UNIQUE KEY uk_rule_code (rule_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预警规则与阈值配置（可后台维护）';

CREATE TABLE IF NOT EXISTS alert_interventions (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  alert_id    BIGINT       NOT NULL,
  patient_id  BIGINT       NULL,
  query_text  VARCHAR(512) NULL COMMENT '用于检索干预知识的查询串',
  suggestion  TEXT         NULL COMMENT '个性化干预建议',
  refs_json   TEXT         NULL COMMENT '引用片段：[{chunkId,code,title,score}]',
  source      VARCHAR(16)  NOT NULL DEFAULT 'rule' COMMENT 'rag / rule',
  create_time DATETIME     NOT NULL,
  KEY idx_alert (alert_id),
  KEY idx_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预警对应的 RAG 个性化干预建议';

-- ------------------------------------------------------------
-- 4. 既有表加列
-- ------------------------------------------------------------
CALL add_column_if_not_exists('alert_records', 'rule_code',
  'rule_code VARCHAR(48) NULL COMMENT ''触发规则编码（alert_rules.rule_code）'' AFTER alert_type');
CALL add_column_if_not_exists('alert_records', 'risk_score',
  'risk_score SMALLINT NULL COMMENT ''触发生成时的风险评分 0-100'' AFTER alert_level');
CALL add_column_if_not_exists('alert_records', 'evidence_json',
  'evidence_json TEXT NULL COMMENT ''证据快照：因子贡献/近7日打卡序列等'' AFTER alert_content');
CALL add_column_if_not_exists('alert_records', 'handle_result',
  'handle_result VARCHAR(32) NULL COMMENT ''处置结果：CONTACTED/PLAN_ADJUSTED/REVISIT_BOOKED/CLOSED'' AFTER handle_remark');

CALL add_column_if_not_exists('followup_records', 'training_score',
  'training_score TINYINT NULL COMMENT ''打卡原值：训练 1按量/2部分/3基本没做'' AFTER compliance_score');
CALL add_column_if_not_exists('followup_records', 'wear_score',
  'wear_score TINYINT NULL COMMENT ''打卡原值：遮盖或戴镜 1全程/2基本/3大部分没做到'' AFTER training_score');
CALL add_column_if_not_exists('followup_records', 'outdoor_score',
  'outdoor_score TINYINT NULL COMMENT ''打卡原值：户外 1≥2h/2 1-2h/3不足1h'' AFTER wear_score');

CALL add_index_if_not_exists('alert_records', 'idx_rule_code', 'rule_code');
CALL add_index_if_not_exists('followup_records', 'idx_patient_type_date', 'patient_id, followup_type, followup_date');

-- ------------------------------------------------------------
-- 5. 预警规则种子（INSERT IGNORE：已存在不覆盖后台改过的参数）
-- ------------------------------------------------------------
INSERT IGNORE INTO alert_rules
  (rule_code, rule_name, alert_type, alert_level, params_json, basis_text, basis_source, enabled, update_time)
VALUES
('LOST_30D', '随访流失预警', 1, 2,
 '{"days":30,"level3Days":60}',
 '业务口径：超过 30 天未随访视为流失风险，超过 60 天升级为紧急。项目既定运营参数，非临床指南阈值，后续按机构数据校准。',
 '项目需求（原 AlertServiceImpl 常量 LOST_DAYS=30）', 1, NOW()),

('CONCENTRATED_GAP', '集中建档空档预警', 2, 2,
 '{"days":3,"minCount":5}',
 '防飞单审计口径：同一顾问连续 3 天每日新建档 ≥5 人，提示可能批量占档。工程设定，待机构数据校准。',
 '项目需求（防飞单审计，原 GapDays=3/GapMinCount=5）', 1, NOW()),

('CONCENTRATED_CLOSE', '集中结案飞单嫌疑', 4, 3,
 '{"days":3,"minCount":5}',
 '防飞单审计口径：同一顾问连续 3 天每日结案 ≥5 人，提示可能集中结案规避审计。工程设定，待机构数据校准。',
 '需求对齐 v1.4（防飞单）', 1, NOW()),

('CHECKIN_POOR_DAY', '当日训练/遮盖未达标', 3, 2,
 '{"badLevel":3,"allWorstLevel":3}',
 '当日训练“基本没做”或遮盖“大部分没做到”即日提醒顾问介入；三项全差升级为紧急。属业务规则，并非临床阈值，需康复师访谈校准。',
 '需求对齐 v1.7（打卡口径）', 1, NOW()),

('ADHERENCE_RISK', '依从性风险评分预警', 3, 2,
 '{"weights":{"avg":30,"trend":20,"miss":15,"badItem":20,"overdue":10,"scale":5},"cutoffs":{"level3":70,"level2":50,"level1":30},"params":{"windowDays":7,"trendDays":14,"overdueRefDays":14,"trendSlopeRef":1.0,"reAlertDays":7}}',
 '可解释风险评分卡：近7日依从性均值低、14天趋势下降斜率、缺卡率、训练/遮盖未达标占比、随访逾期、量表负向六个因子加权（0-100），按 30/50/70 切为 1/2/3 级。权重与切点为工程设定，临床观察提示依从性差与疗效显著下降相关（如漆争艳等 2011：依从性好治愈率 95.2% vs 差 14.3%），仍需 3-5 位康复师访谈校准后定稿。',
 '工程设定 + 文献线索（漆争艳等，国际眼科杂志 2011;11(3):512-514）', 1, NOW());

-- ------------------------------------------------------------
-- 6. 清理幂等工具过程
-- ------------------------------------------------------------
DROP PROCEDURE IF EXISTS add_column_if_not_exists;
DROP PROCEDURE IF EXISTS add_index_if_not_exists;

SELECT 'kb_documents' AS tbl, COUNT(*) AS total FROM kb_documents
UNION ALL SELECT 'kb_chunks', COUNT(*) FROM kb_chunks
UNION ALL SELECT 'alert_rules', COUNT(*) FROM alert_rules
UNION ALL SELECT 'alert_rules_enabled', COUNT(*) FROM alert_rules WHERE enabled = 1;
