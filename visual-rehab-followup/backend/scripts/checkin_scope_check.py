"""
患者端每日训练打卡验收：字段口径、依从性折算、预警分级、校验分支。

跑之前确保后端在 8080、且患者账号 patient01 已绑定档案。
脚本会自己清理产生的打卡记录与预警，不留脏数据。
"""
import json
import os
import subprocess
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080"
MYSQL = r"D:/Program Files/MYSQL/mysql-8.0.46-winx64/bin/mysql.exe"
DB = "rehab_followup_system"
ENV = {**os.environ, "MYSQL_PWD": os.environ.get("MYSQL_PWD", "")}
if not ENV["MYSQL_PWD"]:
    raise SystemExit("请先设置 MYSQL_PWD 环境变量（MySQL root 口令）再运行本脚本")

fail = 0


def sql(query):
    r = subprocess.run(
        [MYSQL, "--default-character-set=utf8mb4", "-uroot", "-N", "-B", DB, "-e", query],
        capture_output=True, text=True, encoding="utf-8", env=ENV,
    )
    if r.returncode != 0 and r.stderr:
        print("  ! SQL 失败:", r.stderr.strip()[:120])
    return [line for line in r.stdout.strip().splitlines() if line]


def call(path, token=None, method="GET", body=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=40) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode())


def expect_compliance(this_score):
    """档案依从性 = 近 7 天自报均值（含本次），用 SQL 复算期望值"""
    row = sql(
        "SELECT ROUND((IFNULL(SUM(compliance_score),0) + %d) / (COUNT(*) + 1)) "
        "FROM followup_records WHERE followup_type=4 AND patient_id=2 "
        "AND followup_date >= CURDATE() - INTERVAL 6 DAY AND followup_date < CURDATE()" % this_score)
    return row[0] if row else "?"


def cleanup_today():
    sql("DELETE FROM followup_records WHERE followup_type=4 AND followup_date >= CURDATE()")


def check(name, ok, detail=""):
    global fail
    if not ok:
        fail += 1
    print(f"[{'OK ' if ok else 'FAIL'}] {name}")
    if detail:
        print(f"        {detail}")


def main():
    before = sql("SELECT IFNULL(MAX(id),0) FROM alert_records")[0]
    baseline = sql("SELECT IFNULL(followup_compliance,-1) FROM patients WHERE id=2")[0]
    cleanup_today()

    st, body = call("/user/login", method="POST", body={"username": "patient01", "password": "123456"})
    if st != 200 or not body.get("data"):
        print("登录失败:", st, body)
        return
    token = body["data"]["token"]

    # 1. 空提交
    st, body = call("/portal/checkin", token, "POST", {"note": ""})
    check("空提交被拦下", "至少填一项" in (body.get("msg") or ""), body.get("msg"))

    # 2. 越界值
    st, body = call("/portal/checkin", token, "POST", {"training": 4})
    check("训练取值越界被拦下", "取值应为 1-3" in (body.get("msg") or ""), body.get("msg"))

    # 3. 全绿：按量完成 + 全程按要求 + 户外 2 小时以上
    st, body = call("/portal/checkin", token, "POST", {"training": 1, "wear": 1, "outdoor": 1})
    row = sql("SELECT content_summary, IFNULL(compliance_score,-1), is_abnormal "
              "FROM followup_records WHERE followup_type=4 AND followup_date >= CURDATE() ORDER BY id DESC LIMIT 1")
    summary = row[0].split("\t") if row else ["", "-1", "-1"]
    check("三项全好：落库摘要为训练口径",
          "按量完成" in summary[0] and "2 小时以上" in summary[0] and "情绪" not in summary[0], summary[0])
    check("三项全好：依从性 5 分且不判异常", summary[1] == "5" and summary[2] == "0",
          f"score={summary[1]} abnormal={summary[2]}")
    alerts = sql(f"SELECT COUNT(*) FROM alert_records WHERE id > {before}")
    check("三项全好：不产生预警", alerts and alerts[0] == "0", f"新增预警 {alerts[0] if alerts else '?'} 条")
    comp = sql("SELECT IFNULL(followup_compliance,-1) FROM patients WHERE id=2")[0]
    want = expect_compliance(5)
    check("三项全好：档案依从性回写为近 7 天均值", comp == want, f"实际 {comp}，期望 {want}")
    cleanup_today()

    # 4. 完成一部分 + 基本做到 + 1-2 小时 → 3 分，仍是正常
    call("/portal/checkin", token, "POST", {"training": 2, "wear": 2, "outdoor": 2})
    row = sql("SELECT IFNULL(compliance_score,-1), is_abnormal FROM followup_records "
              "WHERE followup_type=4 AND followup_date >= CURDATE() ORDER BY id DESC LIMIT 1")
    check("三项一般：依从性折算为 3 分", row and row[0].split("\t")[0] == "3", row[0] if row else "")
    cleanup_today()

    # 5. 训练基本没做 → 预警 level 2
    st, body = call("/portal/checkin", token, "POST", {"training": 3, "wear": 1, "outdoor": 1})
    row = sql(f"SELECT alert_level, alert_content FROM alert_records WHERE id > {before} ORDER BY id DESC LIMIT 1")
    lvl = row[0].split("\t") if row else []
    check("训练没做：触发 2 级预警", lvl and lvl[0] == "2", lvl[0] if lvl else "无预警")
    check("训练没做：预警文案说训练", lvl and "基本没做训练" in lvl[1], lvl[1] if lvl else "")
    check("训练没做：回执提示已同步顾问", "随访顾问" in (body.get("data") or ""), (body.get("data") or "")[:40])
    comp = sql("SELECT IFNULL(followup_compliance,-1) FROM patients WHERE id=2")[0]
    want = expect_compliance(4)
    check("训练没做：档案依从性随之下降", comp == want, f"实际 {comp}，期望 {want}")
    cleanup_today()

    # 6. 三项全差 → level 3
    call("/portal/checkin", token, "POST", {"training": 3, "wear": 3, "outdoor": 3})
    row = sql(f"SELECT alert_level FROM alert_records WHERE id > {before} ORDER BY id DESC LIMIT 1")
    check("三项全差：升到 3 级预警", row and row[0] == "3", f"level={row[0] if row else '无'}")
    comp = sql("SELECT IFNULL(followup_compliance,-1) FROM patients WHERE id=2")[0]
    want = expect_compliance(1)
    check("三项全差：档案依从性降到最低档", comp == want, f"实际 {comp}，期望 {want}")

    # 7. 当天重复提交
    st, body = call("/portal/checkin", token, "POST", {"training": 1})
    check("当天第二次被拦下", "已经打过卡" in (body.get("msg") or ""), body.get("msg"))

    # 清理
    cleanup_today()
    sql(f"DELETE FROM alert_records WHERE id > {before}")
    sql(f"UPDATE patients SET followup_compliance={baseline} WHERE id=2")
    left = sql("SELECT COUNT(*) FROM followup_records WHERE followup_type=4")[0]
    print(f"\n测试数据已清理，随访自报记录剩余 {left} 条，档案依从性已恢复为 {baseline}")
    print("失败用例：" + (str(fail) if fail else "0"))


if __name__ == "__main__":
    main()
