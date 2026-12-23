-- ============================================================================
-- 区域维度演示数据（v1.5）
--
-- 目的：让「区域经理」这一角色有真实可对比的数据，而不是登录后看到一片 0。
-- 口径：region_code 用 GB/T 2260 前缀，长度即层级（2 位省 / 4 位市 / 6 位区县）。
--   - 北京：3 家医院（110101/110102/110103），顾问 region_code = 11
--   - 上海：1 家医院（310101），顾问 region_code = 31
--   - 患者 21 故意保留「无医院、无顾问」，用于验证「未分配患者区域经理看不到」
--
-- 幂等：可重复执行，已存在的医院/账号不会重复插入。
-- ============================================================================

use rehab_followup_system;

-- 演示账号统一口令 123456（复用现有 BCrypt 哈希）
set @pwd = '$2a$10$u6B.l6QgmuMFpPGpsP2qa.XaSj7Zk7q7rLkuvbycQdayTMpwG00V6';

-- ---------------------------------------------------------------- 上海医院
insert into hospitals (hospital_name, region_code, address, contact_name, contact_phone, status, deleted, create_time, update_time)
select '沪上视光中心', '310101', '上海市黄浦区西藏南路 288 号', '沈主任', '021-63001234', 1, 0, now(), now()
from dual
where not exists (select 1 from hospitals where hospital_name = '沪上视光中心');

set @sh_hosp = (select id from hospitals where hospital_name = '沪上视光中心' limit 1);

-- ---------------------------------------------------------------- 账号
-- 北京顾问 / 医生统一挂北京区域
update users set region_code = '11'
where role in (2, 3) and (region_code is null or region_code = '');

-- 上海顾问
insert into users (username, password, phone, real_name, gender, role, hospital_id, region_code, employee_no, account_status, deleted, create_time, update_time)
select 'test_sh', @pwd, '13800138011', '上海顾问小林', 1, 2, @sh_hosp, '31', 'SH001', 1, 0, now(), now()
from dual
where not exists (select 1 from users where username = 'test_sh');

set @sh_user = (select id from users where username = 'test_sh' limit 1);

-- 区域经理：北京 / 上海各一个，用来验证「两个经理看到的数据不重叠」
insert into users (username, password, phone, real_name, gender, role, hospital_id, region_code, employee_no, account_status, deleted, create_time, update_time)
select 'region_bj', @pwd, '13800138021', '北京区域经理', 1, 5, null, '11', 'RM1100', 1, 0, now(), now()
from dual
where not exists (select 1 from users where username = 'region_bj');

insert into users (username, password, phone, real_name, gender, role, hospital_id, region_code, employee_no, account_status, deleted, create_time, update_time)
select 'region_sh', @pwd, '13800138022', '上海区域经理', 1, 5, null, '31', 'RM3100', 1, 0, now(), now()
from dual
where not exists (select 1 from users where username = 'region_sh');

-- ---------------------------------------------------------------- 患者归属
-- 19/20 划到上海，21 保持未分配（演示口径边界）
update patients set real_name = '吴敏', phone = '13900001019', hospital_id = @sh_hosp,
       current_consultant_id = @sh_user, primary_disease = '弱视', secondary_disease = '屈光不正'
where id = 19;

update patients set real_name = '郑浩', phone = '13900001020', hospital_id = @sh_hosp,
       current_consultant_id = @sh_user, primary_disease = '近视', secondary_disease = '散光'
where id = 20;

update patients set real_name = '林小雨', phone = '13900001021',
       hospital_id = null, current_consultant_id = null
where id = 21;

-- ---------------------------------------------------------------- 上海随访记录
-- 先清掉这两个患者可能存在的旧联调记录，保证重复执行不叠加
delete from followup_records where patient_id in (19, 20);

insert into followup_records
  (patient_id, consultant_id, hospital_id, followup_type, followup_date, content_summary,
   compliance_score, completion_rate, is_abnormal, next_followup_date, deleted, create_time, update_time)
values
  (19, @sh_user, @sh_hosp, 1, now() - interval 12 day,
   '首次电话随访：家长已按医嘱配镜，遮盖训练每天 4 小时，孩子配合度一般，已指导用贴纸奖励表',
   4, 75, 0, curdate() - interval 2 day, 0, now() - interval 12 day, now() - interval 12 day),
  (19, @sh_user, @sh_hosp, 1, now() - interval 2 day,
   '复查反馈：左眼视力由 0.4 提升到 0.5，遮盖时长基本达标，精细目力训练需加强',
   4, 100, 0, curdate() + interval 12 day, 0, now() - interval 2 day, now() - interval 2 day),
  (20, @sh_user, @sh_hosp, 2, now() - interval 8 day,
   '电话随访：孩子近期作业多，训练时长不足，每日仅完成 20 分钟，家长表示会调整作息',
   3, 50, 1, curdate() + interval 3 day, 0, now() - interval 8 day, now() - interval 8 day);

-- 上海随访计划
delete from followup_plans where patient_id in (19, 20);
insert into followup_plans (patient_id, consultant_id, next_followup_date, followup_frequency, plan_status, deleted, create_time, update_time)
values
  (19, @sh_user, curdate() + interval 12 day, '每两周', 1, 0, now(), now()),
  (20, @sh_user, curdate() + interval 3 day, '每周', 1, 0, now(), now());

-- ---------------------------------------------------------------- 校验输出
select '医院' as t, id, hospital_name, region_code from hospitals order by id;
select '账号' as t, id, username, real_name, role, region_code from users where role in (2, 3, 5) order by role, id;
select '患者' as t, id, real_name, hospital_id, current_consultant_id from patients order by id;
