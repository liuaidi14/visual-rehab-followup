# -*- coding: utf-8 -*-
"""可解释依从性风险评分 + 预警闭环验收。

验证链路：
  合成近 14 天打卡（前 7 天高分 → 后 7 天全 1 分，且训练/遮盖多次未达标、随访逾期）
  → POST /alert/scan
  → 断言 ADHERENCE_RISK 预警生成、risk_score 与 evidence_json 因子吻合
  → 断言 patient_risk_snapshots 有当日快照
  → 断言 alert_interventions 有干预建议（RAG 命中来源或规则模板）
  → 再次扫描不重复生成（去重）
  → 处理预警（handleResult=CONTACTED）写入 handle_result 与 operation_logs
  → 清理全部测试数据并恢复患者档案

前置：后端 8080 启动；设置 MYSQL_PWD；管理员账号 ADMIN_USER/ADMIN_PASS（默认 admin / 123456）；
      MySQL 客户端路径可用环境变量 MYSQL_BIN 覆盖（默认沿用 checkin_scope_check.py 的路径）。
用法：python -X utf8 backend/scripts/alert_rule_check.py
"""
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ.get("BASE", "http://127.0.0.1:8080")
MYSQL = os.environ.get("MYSQL_BIN", r"D:/Program Files/MYSQL/mysql-8.0.46-winx64/bin/mysql.exe")
DB = "rehab_followup_system"
ADMIN_USER = os.environ.get("ADMIN_USER", "admin")
ADMIN_PASS = os.environ.get("ADMIN_PASS", "123456")
ENV = {**os.environ, "MYSQL_PWD": os.environ.get("MYSQL_PWD", "")}

fail = 0


def sql(query):
    r = subprocess.run(
        [MYSQL, "--default-character-set=utf8mb4", "-uroot", "-N", "-B", DB, "-e", query],
        capture_output=True, text=True, encoding="utf-8", env=ENV,
    )
    if r.returncode != 0 and r.stderr:
        print("  ! SQL 失败:", r.stderr.strip()[:200])
    return [line for line in r.stdout.strip().splitlines() if line]


def call(path, token=None, method="GET", body=None, timeout=60):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"code": e.code, "msg": raw[:200]}


def login(username, password):
    st, body = call("/user/login", method="POST", body={"username": username, "password": password})
    if st != 200 or body.get("code") != 200:
        raise SystemExit(f"登录失败 {username}: {st} {body}")
    return body["data"]["token"]


def check(name, ok, detail=""):
    global fail
    if not ok:
        fail += 1
    print(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f" | {detail}" if detail else ""))


def main():
    if not ENV["MYSQL_PWD"]:
        raise SystemExit("请先设置 MYSQL_PWD 环境变量（MySQL root 口令）再运行本脚本")
    if not os.path.exists(MYSQL):
        raise SystemExit(f"找不到 mysql 客户端：{MYSQL}，可设置环境变量 MYSQL_BIN 指定")

    admin = login(ADMIN_USER, ADMIN_PASS)

    # 0) 定位患者（patient01 绑定档案）
    row = sql("SELECT p.id, IFNULL(p.current_consultant_id,0), IFNULL(p.hospital_id,0), "
              "IFNULL(DATE_FORMAT(p.next_followup_date,'%Y-%m-%d'),'NULL'), IFNULL(p.followup_compliance,-1), "
              "IFNULL(p.status,-1), IFNULL(p.followup_status,-1) "
              "FROM patients p JOIN users u ON p.user_id=u.id WHERE u.username='patient01' LIMIT 1")
    if not row:
        raise SystemExit("未找到 patient01 绑定的患者档案（先确保演示数据已导入）")
    parts = row[0].split("\t")
    pid, consultant_id, hospital_id = int(parts[0]), parts[1], parts[2]
    base_next, base_comp, base_status, base_fstatus = parts[3], parts[4], parts[5], parts[6]
    print(f"测试患者 id={pid}, consultant={consultant_id}, 基线 next_followup={base_next}, compliance={base_comp}")

    today = sql("SELECT CURDATE()")[0]
    max_alert_before = int(sql("SELECT IFNULL(MAX(id),0) FROM alert_records")[0])
    max_log_before = int(sql("SELECT IFNULL(MAX(id),0) FROM operation_logs")[0])
    snap_before = int(sql(f"SELECT COUNT(*) FROM patient_risk_snapshots WHERE patient_id={pid} AND eval_date=CURDATE()")[0])

    created_alert_ids = []
    try:
        # 1) 清理上次残留 + 造数据
        sql(f"DELETE FROM followup_records WHERE patient_id={pid} AND content_summary LIKE 'RAG_AR_CHK%'")
        now_txt = time.strftime("%Y-%m-%d %H:%M:%S")
        early = [5, 5, 4, 5, 4, 5, 4]
        late = [1, 1, 1, 1, 1, 1, 1]
        late_bad = [(2, 2), (3, 2), (3, 3), (2, 2), (3, 1), (3, 2), (2, 3)]  # (training, wear)
        rows_sql = []
        for i, score in enumerate(early):
            days_ago = 13 - i
            rows_sql.append(
                f"({pid}, 4, {consultant_id}, {hospital_id}, {score}, 1, 1, 1, "
                f"DATE_SUB(NOW(), INTERVAL {days_ago} DAY), 'RAG_AR_CHK', 0, 1, '{now_txt}', '{now_txt}')")
        for i, score in enumerate(late):
            days_ago = 6 - i
            tr, wr = late_bad[i]
            rows_sql.append(
                f"({pid}, 4, {consultant_id}, {hospital_id}, {score}, {tr}, {wr}, 1, "
                f"DATE_SUB(NOW(), INTERVAL {days_ago} DAY), 'RAG_AR_CHK', 0, 1, '{now_txt}', '{now_txt}')")
        sql("INSERT INTO followup_records (patient_id, followup_type, consultant_id, hospital_id, "
            "compliance_score, training_score, wear_score, outdoor_score, followup_date, content_summary, "
            "is_abnormal, deleted, create_time, update_time) VALUES " + ",".join(rows_sql))
        cnt = int(sql(f"SELECT COUNT(*) FROM followup_records WHERE patient_id={pid} AND content_summary='RAG_AR_CHK'")[0])
        check("合成 14 天打卡序列", cnt == 14, f"写入 {cnt} 条")
        # 让随访逾期 3 天，触发 overdue 因子
        sql(f"UPDATE patients SET next_followup_date = DATE_SUB(CURDATE(), INTERVAL 3 DAY), status=0, followup_status=2 WHERE id={pid}")

        # 2) 触发扫描
        st, body = call("/alert/scan", admin, "POST")
        check("POST /alert/scan 成功", st == 200 and (body or {}).get("code") == 200, str((body or {}).get("data"))[:180])
        scan_data = (body or {}).get("data") or {}
        check("扫描返回含 adherenceRiskCount/generated 字段",
              "adherenceRiskCount" in scan_data and "generated" in scan_data,
              f"adherenceRiskCount={scan_data.get('adherenceRiskCount')} generated={scan_data.get('generated')}")

        # 3) 预警断言
        arows = sql(f"SELECT id, risk_score, alert_level, rule_code, evidence_json FROM alert_records "
                    f"WHERE patient_id={pid} AND rule_code='ADHERENCE_RISK' AND id > {max_alert_before} "
                    f"ORDER BY id DESC LIMIT 1")
        if not arows:
            arows = sql(f"SELECT id, risk_score, alert_level, rule_code, evidence_json FROM alert_records "
                        f"WHERE patient_id={pid} AND rule_code='ADHERENCE_RISK' AND handle_status=0 ORDER BY id DESC LIMIT 1")
        if not arows:
            check("生成 ADHERENCE_RISK 预警", False, "未生成（可能规则被停用 / 患者不满足条件 / 已有未处理同类预警）")
            raise SystemExit(1)
        aid, risk_score, alert_level, rule_code, evidence_json = arows[0].split("\t", 4)
        aid = int(aid)
        created_alert_ids.append(aid)
        risk_score = int(risk_score)
        alert_level = int(alert_level)
        ev = json.loads(evidence_json)
        check("生成 ADHERENCE_RISK 预警", rule_code == "ADHERENCE_RISK", f"alert_id={aid}")
        check("风险评分达到预警切点（≥30）", risk_score >= 30, f"risk_score={risk_score}, level={alert_level}")
        check("预警等级与切点一致", alert_level in (1, 2, 3) and alert_level == ev.get("level"),
              f"level={alert_level} evidence.level={ev.get('level')}")
        factors = {f["code"]: f for f in ev.get("factors", [])}
        check("证据含六因子且含 avg/trend/badItem",
              all(k in factors for k in ("avg", "trend", "miss", "badItem", "overdue", "scale")),
              ",".join(factors.keys()))
        check("因子贡献与总分吻合（±3）",
              abs(sum(float(f["contribution"]) for f in factors.values()) - risk_score) <= 3,
              f"sum={sum(float(f['contribution']) for f in factors.values()):.1f} score={risk_score}")
        check("avg 与 trend 因子在走低序列下贡献 > 0",
              float(factors["avg"]["contribution"]) > 10 and float(factors["trend"]["contribution"]) > 1,
              f"avg={factors['avg']['contribution']} trend={factors['trend']['contribution']}")
        check("缺卡因子为 0（14 天每天都有打卡）", float(factors["miss"]["contribution"]) == 0,
              f"miss={factors['miss']['contribution']}")

        # 4) 快照
        srow = sql(f"SELECT score, risk_level FROM patient_risk_snapshots WHERE patient_id={pid} AND eval_date=CURDATE()")
        check("写入当日风险快照且分数一致", bool(srow) and int(srow[0].split("\t")[0]) == risk_score,
              f"snapshot={srow}")

        # 5) 干预建议
        irow = sql(f"SELECT id, IFNULL(source,''), IFNULL(suggestion,''), IFNULL(refs_json,'') FROM alert_interventions WHERE alert_id={aid} ORDER BY id DESC LIMIT 1")
        check("生成 alert_interventions 干预建议", bool(irow) and len(irow[0].split("\t", 3)[2].strip()) > 5,
              irow[0][:180] if irow else "无记录")
        if irow:
            ip = irow[0].split("\t", 3)
            check("干预建议来源合法（rag/rule）", ip[1] in ("rag", "rule"), f"source={ip[1]}")
            if ip[1] == "rag":
                check("RAG 干预建议带引用 refs_json", bool(ip[3].strip()), ip[3][:120])

        # 6) 去重：再扫一次，不应新增
        cnt_before = int(sql(f"SELECT COUNT(*) FROM alert_records WHERE patient_id={pid} AND rule_code='ADHERENCE_RISK' AND id > {max_alert_before}")[0])
        call("/alert/scan", admin, "POST")
        cnt_after = int(sql(f"SELECT COUNT(*) FROM alert_records WHERE patient_id={pid} AND rule_code='ADHERENCE_RISK' AND id > {max_alert_before}")[0])
        check("未处理期间重复扫描不重复生成", cnt_after == cnt_before, f"{cnt_before} → {cnt_after}")

        # 7) 处理并留痕
        st, body = call(f"/alert/{aid}/handle", admin, "PUT",
                        {"handleRemark": "自动化验收：已电话联系家长", "handleResult": "CONTACTED"})
        check("处理预警接口成功", st == 200 and (body or {}).get("code") == 200, str(body)[:160])
        hrow = sql(f"SELECT handle_status, IFNULL(handle_result,'') FROM alert_records WHERE id={aid}")
        check("handle_status=1 且 handle_result=CONTACTED",
              bool(hrow) and hrow[0].split("\t")[0] == "1" and hrow[0].split("\t")[1] == "CONTACTED", str(hrow))
        lrow = sql(f"SELECT COUNT(*) FROM operation_logs WHERE module='预警中心' AND operation_type='处理预警' AND target_id={aid}")
        check("处理预警写入 operation_logs", bool(lrow) and int(lrow[0]) >= 1, f"logs={lrow}")

        # 8) /alert/page 返回新字段（ruleName / intervention / evidence）
        st, body = call("/alert/page?pageNum=1&pageSize=50&handleStatus=1", admin)
        items = ((body or {}).get("data") or {}).get("list") or []
        hit = next((x for x in items if x.get("id") == aid), None)
        check("预警列表 VO 含 ruleName/evidence/intervention/handleResultName",
              bool(hit) and bool(hit.get("ruleName")) and hit.get("handleResultName") is not None
              and (hit.get("intervention") is not None or hit.get("evidence") is not None),
              f"ruleName={hit.get('ruleName') if hit else None}")

        # 9) effect-stats 接口
        st, body = call("/alert/effect-stats", admin)
        d = (body or {}).get("data") or {}
        check("GET /alert/effect-stats 返回分组统计",
              st == 200 and (body or {}).get("code") == 200 and "groupCompare" in d and "byRule" in d,
              f"handled={d.get('handled')}")

    finally:
        # 清理：只删本次测试产生的数据
        print("\n清理测试数据 ...")
        for aid in created_alert_ids:
            sql(f"DELETE FROM alert_interventions WHERE alert_id={aid}")
            sql(f"DELETE FROM alert_records WHERE id={aid}")
        sql(f"DELETE FROM alert_records WHERE patient_id={pid} AND rule_code='ADHERENCE_RISK' AND id > {max_alert_before}")
        sql(f"DELETE FROM operation_logs WHERE module='预警中心' AND operation_type='处理预警' AND id > {max_log_before}")
        sql(f"DELETE FROM followup_records WHERE patient_id={pid} AND content_summary LIKE 'RAG_AR_CHK%'")
        if snap_before == 0:
            sql(f"DELETE FROM patient_risk_snapshots WHERE patient_id={pid} AND eval_date=CURDATE()")
        nf = "NULL" if base_next == "NULL" else f"'{base_next}'"
        comp = "NULL" if base_comp == "-1" else base_comp
        sql(f"UPDATE patients SET next_followup_date={nf}, followup_compliance={comp}, "
            f"status={base_status}, followup_status={base_fstatus} WHERE id={pid}")
        left = sql(f"SELECT COUNT(*) FROM followup_records WHERE patient_id={pid} AND content_summary LIKE 'RAG_AR_CHK%'")
        print("残留测试打卡:", left)
        # 恢复 patient 的档案依从性：若基线为空（NULL）保持 NULL；否则按近 7 天打卡重算一次近似值过于复杂，恢复原值即可
        print("已恢复患者档案基线字段")

    print(f"\n失败用例：{fail}")
    sys.exit(0 if fail == 0 else 1)


if __name__ == "__main__":
    main()
