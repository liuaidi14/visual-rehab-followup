-- ============================================================
-- 极度康复随访管理系统 · 增量升级脚本（v1.2）
-- 内容：AI 心理助手模块（会话 / 消息 / 知识库）
-- 幂等：CREATE TABLE IF NOT EXISTS，可重复安全执行
-- ============================================================

USE rehab_followup_system;

-- ============================================================
-- 一、AI 会话主表
-- 一次「打开助手 → 多轮对话 → 关闭」视为一个会话
-- ============================================================
CREATE TABLE IF NOT EXISTS ai_conversations (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'pk',
  user_id BIGINT NOT NULL COMMENT 'user id',
  patient_id BIGINT NULL COMMENT 'related patient id',
  title VARCHAR(128) NULL COMMENT 'conversation title',
  topic TINYINT NULL COMMENT '1-study 2-life 3-psych 4-affair',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1-active 2-transferred 3-closed',
  message_count INT NOT NULL DEFAULT 0 COMMENT 'message count',
  last_message VARCHAR(512) NULL COMMENT 'last message preview',
  last_time DATETIME NULL COMMENT 'last message time',
  transfer_reason VARCHAR(255) NULL COMMENT 'transfer reason',
  transfer_time DATETIME NULL COMMENT 'transfer time',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user (user_id),
  KEY idx_patient (patient_id),
  KEY idx_user_status (user_id, status),
  KEY idx_last_time (last_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ai conversation';

-- ============================================================
-- 二、AI 消息明细表
-- ============================================================
CREATE TABLE IF NOT EXISTS ai_messages (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'pk',
  conversation_id BIGINT NOT NULL COMMENT 'conversation id',
  role VARCHAR(16) NOT NULL COMMENT 'user / assistant / system',
  content TEXT NOT NULL COMMENT 'message content',
  content_type VARCHAR(16) NOT NULL DEFAULT 'text' COMMENT 'text / remind / faq',
  topic TINYINT NULL COMMENT 'classified topic',
  source VARCHAR(16) NULL COMMENT 'bailian / local / rule',
  ref_faq_id BIGINT NULL COMMENT 'matched faq id',
  risk TINYINT NOT NULL DEFAULT 0 COMMENT '1-risk detected',
  prompt_tokens INT NULL COMMENT 'prompt tokens',
  completion_tokens INT NULL COMMENT 'completion tokens',
  cost_ms INT NULL COMMENT 'cost milliseconds',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_conversation (conversation_id, id),
  KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ai message';

-- ============================================================
-- 三、AI 知识库（FAQ）
-- 未配置大模型 Key 时，本地检索走这张表；也可作为大模型的检索增强来源
-- ============================================================
CREATE TABLE IF NOT EXISTS ai_faqs (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'pk',
  category TINYINT NOT NULL DEFAULT 4 COMMENT '1-study 2-life 3-psych 4-affair',
  question VARCHAR(255) NOT NULL COMMENT 'standard question',
  keywords VARCHAR(512) NULL COMMENT 'keywords, comma separated',
  answer TEXT NOT NULL COMMENT 'answer text',
  priority INT NOT NULL DEFAULT 0 COMMENT 'higher first',
  hit_count INT NOT NULL DEFAULT 0 COMMENT 'hit count',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1-enabled 0-disabled',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_category (category),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ai faq knowledge base';

-- ============================================================
-- 四、内置知识库种子数据（幂等：按 question 判重）
-- ============================================================
DROP PROCEDURE IF EXISTS seed_faq;
DELIMITER $$
CREATE PROCEDURE seed_faq(
  IN p_category TINYINT,
  IN p_question VARCHAR(255),
  IN p_keywords VARCHAR(512),
  IN p_answer TEXT,
  IN p_priority INT
)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM ai_faqs WHERE question = p_question COLLATE utf8mb4_0900_ai_ci) THEN
    -- 种子文案里的 \n 在部分 sql_mode 下不会被解释成换行，这里统一替换成真正的换行符
    INSERT INTO ai_faqs(category, question, keywords, answer, priority)
    VALUES (p_category, p_question, p_keywords, REPLACE(p_answer, CHAR(92, 110), CHAR(10)), p_priority);
  END IF;
END$$
DELIMITER ;

-- 心理类
CALL seed_faq(3, '最近总是睡不着，怎么办？',
  '失眠,睡不着,入睡困难,睡眠,半夜醒',
  '睡眠问题在康复期很常见，可以先从这几步做起：\n1. 固定作息：每天同一时间上床、同一时间起床，周末也尽量不差太多。\n2. 睡前 1 小时远离手机和短视频，光线调暗。\n3. 下午 3 点后不喝咖啡、浓茶、功能饮料。\n4. 躺下 20 分钟还睡不着，就起来做点安静的事，有困意再回床上，不要在床上"努力睡"。\n5. 白天保证 30 分钟左右的户外活动，但睡前 3 小时不要剧烈运动。\n如果连续两周以上睡眠差、白天明显受影响，建议在随访时告诉你的医生，不要自行加药或停药。', 90);

CALL seed_faq(3, '情绪低落、提不起劲是正常的吗？',
  '情绪低落,抑郁,没兴趣,提不起劲,开心不起来,心情差',
  '康复期出现情绪波动是常见的，尤其是减药、换药、生活压力变化的阶段。可以这样判断：\n· 如果是"遇到事情心情不好，过一两天能缓过来"，多数是正常波动。\n· 如果连续两周以上，几乎每天大部分时间都情绪低落、对以前喜欢的事失去兴趣，还伴随睡眠、食欲、注意力改变，就需要重视。\n建议把这个情况记录在情绪日记里（时间、事件、情绪强度 1-10 分），下次随访时给医生看，这比"我感觉不太好"更能帮助医生判断。', 85);

CALL seed_faq(3, '药物有副作用，我可以自己停药吗？',
  '停药,副作用,减药,自己停药,药物反应,发胖,手抖',
  '请不要自行停药或减量。突然停药可能出现撤药反应（头晕、心慌、失眠加重、烦躁），也可能导致症状反弹。\n如果出现让你难受的副作用，正确做法是：\n1. 记录副作用的具体表现、出现时间、严重程度。\n2. 尽快联系你的随访顾问或主治医生，说明情况。\n3. 由医生判断是调整剂量、换药还是加用对症处理。\n绝大多数副作用是可以被处理或耐受期后缓解的，及时沟通比硬扛更安全。', 95);

CALL seed_faq(3, '家里人不太理解我的病，怎么沟通？',
  '家人不理解,家属,沟通,歧视,病耻感,别人怎么看,家里人,家人,不理解,怎么沟通,解释',
  '病耻感和家属误解是康复路上很实际的阻力。可以尝试：\n1. 先用"具体表现"代替"病名"沟通，比如"我现在注意力集中不了 20 分钟"，比"我有精神病"更容易被听进去。\n2. 邀请家属一起参加一次随访或家属课堂，由医生解释，比你自己解释更有效。\n3. 给家属一两条可执行的事，比如"我情绪不好的时候不用劝我，陪我坐一会儿就好"。\n4. 如果家庭冲突激烈，可以向顾问申请家庭干预或转介心理治疗。', 70);

-- 事务办理类
CALL seed_faq(4, '怎么预约复诊？',
  '预约,复诊,挂号,看医生,门诊',
  '预约复诊有三种方式：\n1. 在"我的随访"页面直接选择下次随访时间，顾问会帮你对接门诊号源。\n2. 直接联系你的随访顾问，说明期望的日期和时段。\n3. 通过医院公众号/自助机挂号后，把挂号信息发给顾问备案。\n建议在复诊前 3-5 天完成预约，避免号源紧张。如果临时去不了，请提前一天告知顾问，方便改约。', 80);

CALL seed_faq(4, '随访记录和病历在哪里看？',
  '随访记录,病历,查看,检查报告,档案',
  '进入"我的档案"可以看到：\n· 随访记录：每次随访的时间、方式、内容摘要、下次随访安排。\n· 病历资料：门诊病历、出院小结、检查报告等上传的影像和 PDF。\n· 量表结果：焦虑、抑郁、依从性等量表的历史评分与趋势曲线。\n如果发现有缺失或错误，可以直接在页面上发起"更正申请"，或联系随访顾问处理。', 75);

CALL seed_faq(4, '病历资料怎么上传？',
  '上传,病历,资料,检查单,拍照',
  '在"我的档案 → 病历资料"点击上传即可，支持 jpg / png / gif / webp / bmp / pdf，单个文件不超过 20MB。\n建议：\n1. 拍照时保证文字清晰、四角完整，避免反光。\n2. 一份报告可以拍多张，按顺序上传。\n3. 上传后填写资料类型（门诊病历 / 出院小结 / 检查报告 / 处方）和日期，方便医生查看。\n涉及隐私，这些资料只有你和你的医生、随访顾问可见。', 60);

CALL seed_faq(4, '量表测评多久做一次？',
  '量表,测评,做题,评分,测试',
  '常规节奏是：\n· 焦虑、抑郁量表（如 GAD-7、PHQ-9）：每 2 周一次，症状波动期可每周一次。\n· 服药依从性量表：每月一次。\n· 生活质量量表：每 3 个月一次。\n具体频次由你的医生根据病情设定，系统会在到期时提醒。测评请按最近两周的真实感受作答，不用刻意选"好"的选项，否则会影响医生判断。', 65);

-- 学习类
CALL seed_faq(1, '服药后注意力不集中，影响学习怎么办？',
  '注意力,学习,记不住,效率低,看不进书',
  '注意力下降在康复期比较常见，多数会随病情稳定逐步改善。现阶段可以这样做：\n1. 把任务切小：25 分钟一个单元，中间休息 5 分钟，不要一次坐 2 小时。\n2. 一次只做一件事，把手机放到另一个房间。\n3. 用"外部记忆"代替"脑内记忆"：待办清单、便签、闹钟。\n4. 把最难的内容放在你一天中状态最好的时段。\n5. 允许自己效率只有从前的 60%，这是恢复期，不是能力问题。\n如果注意力问题持续加重并明显影响生活，请在随访时告知医生。', 70);

CALL seed_faq(1, '想复学/返校，需要准备什么？',
  '复学,返校,上学,休学,学校',
  '复学一般需要：\n1. 主治医生出具的"病情稳定、可以返校"的医学意见（部分学校要求指定格式）。\n2. 近期的复诊记录和量表结果。\n3. 与学校心理老师或辅导员提前沟通，说明需要的支持（如阶段性减课、允许请假复诊）。\n建议提前 1-2 个月启动，先小步恢复（先上半天、先上几门课），比一次性全量返校更容易坚持。需要开具证明时联系你的随访顾问，会协助对接医院。', 60);

-- 生活类
CALL seed_faq(2, '康复期能运动吗？做什么合适？',
  '运动,锻炼,跑步,健身,能不能运动',
  '可以，而且推荐。规律运动对情绪和睡眠都有帮助。建议：\n1. 从低强度开始：快走、慢跑、骑车、游泳、八段锦，每周 3-5 次，每次 30 分钟左右。\n2. 循序渐进，以"运动时还能说话"的强度为宜。\n3. 避免过度疲劳和熬夜锻炼。\n4. 如果服用某些药物后容易出现心慌、体位性头晕，运动前先咨询医生，起身和结束时要慢。\n不建议在没有评估的情况下做高强度力量训练或极限运动。', 55);

CALL seed_faq(2, '可以抽烟喝酒吗？',
  '抽烟,喝酒,饮酒,烟酒,咖啡',
  '建议戒烟限酒。\n· 酒精会影响药物代谢和情绪稳定，还会明显增加失眠和冲动风险，康复期最好不饮。\n· 尼古丁会降低部分药物的血药浓度，且本身是焦虑的诱发因素，建议逐步戒断。\n· 咖啡、浓茶、功能饮料建议上午饮用，每天不超过 1-2 杯，下午 3 点后不喝。\n如果戒烟困难，可以跟顾问说，我们会提供替代方案和随访支持。', 60);

CALL seed_faq(2, '能谈恋爱、结婚吗？',
  '恋爱,结婚,感情,婚育,亲密关系',
  '可以。精神心理疾病并不剥夺你建立亲密关系的权利。\n需要注意的几点：\n1. 在病情稳定期开始一段关系，会比波动期更稳。\n2. 是否告知对方由你自己决定，但涉及长期共同生活、婚育计划时，坦诚沟通通常更有利于关系长期稳定。\n3. 部分药物与妊娠相关，如果有生育计划，请提前和医生讨论用药方案，不要自行停药。\n4. 亲密关系中的情绪波动很正常，如果出现明显失控或冲突升级，可以约一次心理疏导。', 50);

DROP PROCEDURE IF EXISTS seed_faq;

-- 已有数据的修正：把字面量 \n 替换成真正的换行（幂等）
UPDATE ai_faqs
SET answer = REPLACE(answer, CHAR(92, 110), CHAR(10))
WHERE INSTR(answer, CHAR(92, 110)) > 0;

-- 已有数据的修正：家属沟通这条补充同义关键词（患者常说"家里人""家人"而不是"家属"），幂等
UPDATE ai_faqs
SET keywords = CONCAT(keywords, ',家里人,家人,不理解,怎么沟通,解释,病耻感')
WHERE question LIKE '%家里人不太理解%' AND INSTR(keywords, '家里人') = 0;

-- ============================================================
-- 五、验证
-- ============================================================
SELECT 'ai_conversations' AS tbl, COUNT(*) AS cnt FROM ai_conversations
UNION ALL SELECT 'ai_messages', COUNT(*) FROM ai_messages
UNION ALL SELECT 'ai_faqs', COUNT(*) FROM ai_faqs;
