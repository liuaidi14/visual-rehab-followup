-- ============================================================
-- v1.6 患者端量表口径切换：GAD-7 焦虑自评 → 训练依从性自评
--
-- 背景：视觉康复产品里患者端自评量表仍是 GAD-7（焦虑），
-- 7 道题全是"感到紧张焦虑/无法停止担忧"，与弱视、近视防控场景无关。
--
-- 做法：
--   1. 复用 scales.id=1（保留 scale_code 外的关联不必要，直接整条改写）；
--   2. 题目改成"问题发生频率"式，选项沿用患者端固定的 完全没有/有几天/一半以上天数/几乎每天（0-3 分），
--      分数越高 = 依从性越差，与 score_rule 的"高分=差"口径一致；
--   3. 清掉旧的 4 条 GAD-7 测试记录，重建 3 条依从性记录，保证趋势图有数据。
-- ============================================================
USE rehab_followup_system;

-- ------------------------------------------------------------
-- 一、改写量表定义
-- ------------------------------------------------------------
UPDATE scales
SET scale_name   = '训练依从性自评',
    scale_code   = 'COMPLIANCE7',
    scale_type   = 2,
    question_json = JSON_ARRAY(
      JSON_OBJECT('q', '因为不舒服或孩子抗拒，遮盖（或戴镜）时间没有达到医生要求'),
      JSON_OBJECT('q', '训练时需要反复催促才能完成'),
      JSON_OBJECT('q', '遮盖期间没有做近距离精细活动（串珠、描红、拼图等）'),
      JSON_OBJECT('q', '每天户外活动不足 2 小时'),
      JSON_OBJECT('q', '读写时趴着、躺着，或眼睛离书本过近'),
      JSON_OBJECT('q', '因为怕被同学看到，偷偷摘下眼罩或眼镜'),
      JSON_OBJECT('q', '错过了预约的复查时间')
    ),
    score_rule   = '{"ranges":[{"min":0,"max":4,"level":"依从性好"},{"min":5,"max":9,"level":"基本依从"},{"min":10,"max":14,"level":"依从性差"},{"min":15,"max":21,"level":"严重不依从"}]}',
    status       = 1
WHERE id = 1;

-- ------------------------------------------------------------
-- 二、重建测试记录（趋势向上 = 分数下降）
-- ------------------------------------------------------------
DELETE FROM scale_records WHERE scale_id = 1;

INSERT INTO scale_records (patient_id, scale_id, consultant_id, total_score, result_level, answer_json, assess_date, remark)
VALUES
  (2, 1, 3, 14, '依从性差',
   JSON_ARRAY(3, 2, 2, 2, 2, 2, 1), '2026-08-21 10:20:00', '暑假期间遮盖执行不稳定'),
  (2, 1, 3, 11, '依从性差',
   JSON_ARRAY(2, 2, 2, 2, 1, 1, 1), '2026-09-21 09:40:00', '开学后与老师沟通，遮盖完成度回升'),
  (2, 1, 3, 8,  '基本依从',
   JSON_ARRAY(2, 1, 1, 2, 1, 1, 0), '2026-10-19 15:10:00', '户外时长已补足，遮盖仍需提醒');

-- ============================================================
-- 三、验证
-- ============================================================
SELECT s.id, s.scale_name, s.scale_type, s.scale_code,
       JSON_LENGTH(s.question_json) AS question_count,
       (SELECT COUNT(*) FROM scale_records r WHERE r.scale_id = s.id) AS record_count
FROM scales s WHERE s.deleted = 0;
