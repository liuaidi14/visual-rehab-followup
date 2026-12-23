-- ============================================================
-- 演示数据对齐：把早期按「精神康复」造的样例数据改成「视觉康复」口径
-- 适用：仅用于演示库 rehab_followup_system，生产不要执行
-- 说明：只改病种/视力/随访话术与训练完成度，不动归属与时间线
-- ============================================================

USE rehab_followup_system;

-- ---------- 1. 病种与视力（视觉康复常见病种） ----------
UPDATE patients SET primary_disease = '弱视', secondary_disease = '屈光不正性弱视（左眼）',
       visual_acuity_left = 0.40, visual_acuity_right = 0.90
WHERE id = 2;

UPDATE patients SET primary_disease = '斜视', secondary_disease = '间歇性外斜视',
       visual_acuity_left = 0.80, visual_acuity_right = 0.70
WHERE id = 3;

UPDATE patients SET primary_disease = '近视', secondary_disease = '轴性近视 -4.50D',
       visual_acuity_left = 0.60, visual_acuity_right = 0.60
WHERE id = 4;

UPDATE patients SET primary_disease = '白内障术后', secondary_disease = '人工晶体眼（右眼）',
       visual_acuity_left = 0.50, visual_acuity_right = 0.40
WHERE id = 5;

UPDATE patients SET primary_disease = '弱视', secondary_disease = '屈光参差性弱视（右眼）',
       visual_acuity_left = 1.00, visual_acuity_right = 0.30
WHERE id = 6;

UPDATE patients SET primary_disease = '低视力', secondary_disease = '先天性白内障',
       visual_acuity_left = 0.15, visual_acuity_right = 0.20
WHERE id = 7;

UPDATE patients SET primary_disease = '散光', secondary_disease = '复合远视散光',
       visual_acuity_left = 0.70, visual_acuity_right = 0.65
WHERE id = 19;

UPDATE patients SET primary_disease = '眼球震颤', secondary_disease = '先天性眼球震颤',
       visual_acuity_left = 0.25, visual_acuity_right = 0.30
WHERE id = 20;

UPDATE patients SET primary_disease = '近视', secondary_disease = '近视防控随访',
       visual_acuity_left = 0.50, visual_acuity_right = 0.50
WHERE id = 21;

-- ---------- 2. 随访话术（改为训练执行与视力复查口径） ----------
UPDATE followup_records SET content_summary = '现场复诊：遮盖训练每天 4 小时，左眼矫正视力 0.4 → 0.5，继续当前方案', completion_rate = 100 WHERE id = 1;
UPDATE followup_records SET content_summary = '月度随访：家长反馈遮盖依从性良好，已预约下月验光复查', completion_rate = 90 WHERE id = 2;
UPDATE followup_records SET content_summary = '微信随访：斜视训练每日 2 次，眼位偏斜次数减少', completion_rate = 75 WHERE id = 3;
UPDATE followup_records SET content_summary = '电话随访：户外活动每天 2 小时，近距离用眼控制在 40 分钟内', completion_rate = 80 WHERE id = 4;
UPDATE followup_records SET content_summary = '现场随访：术后 3 个月，矫正视力稳定，眼压 16/17 mmHg', completion_rate = 100 WHERE id = 5;
UPDATE followup_records SET content_summary = '微信随访：右眼遮盖训练中断一周，家长反映孩子抗拒，已重新讲解方法', completion_rate = 40 WHERE id = 6;
UPDATE followup_records SET content_summary = '电话随访：低视力助视器已配发，家属反馈阅读距离较前改善', completion_rate = 60 WHERE id = 7;
UPDATE followup_records SET content_summary = '微信随访：训练记录表已提交，本周完成 6 天', completion_rate = 85 WHERE id = 8;
UPDATE followup_records SET content_summary = '现场复诊：眼轴较上次增长 0.02mm，建议加强户外活动', completion_rate = 100 WHERE id = 9;
UPDATE followup_records SET content_summary = '电话随访：人工晶体眼眩光感减轻，夜间出行已配戴防护镜', completion_rate = 80 WHERE id = 10;
UPDATE followup_records SET content_summary = '电话随访：复查已预约在本周五，提醒携带既往验光单', completion_rate = 75 WHERE id = 11;
UPDATE followup_records SET content_summary = '电话随访：训练打卡连续 12 天，视力自测无明显变化', completion_rate = 70 WHERE id = 12;
UPDATE followup_records SET content_summary = '自动化联调：近视防控随访，户外活动达标，用眼习惯良好', completion_rate = 75 WHERE id = 13;
UPDATE followup_records SET content_summary = '遮盖训练每天 4 小时，完成度良好', completion_rate = 75 WHERE id = 17;

-- ---------- 3. 病历样例：补病历类型 + 结构化指标 ----------
UPDATE medical_records SET record_type = '验光单' WHERE record_type IS NULL;

SELECT 'patients' AS tbl, COUNT(*) AS total FROM patients
UNION ALL SELECT 'followup_records 有完成度', COUNT(*) FROM followup_records WHERE completion_rate IS NOT NULL;
