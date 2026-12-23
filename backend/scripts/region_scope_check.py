# -*- coding: utf-8 -*-
"""区域经理数据隔离验收"""
import json
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:8080"


def call(path, token=None, method="GET", body=None):
    url = BASE + urllib.parse.quote(path, safe="/?=&%:")
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return r.status, json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw[:120]}


def login(username, password="123456"):
    st, body = call("/user/login", method="POST", body={"username": username, "password": password})
    if st != 200 or body.get("code") != 200:
        raise SystemExit(f"登录失败 {username}: {st} {body}")
    d = body["data"]
    return d["token"], d


def line(title):
    print("\n" + "=" * 68)
    print(title)
    print("=" * 68)


# ---------------------------------------------------------------- 登录
tokens = {}
for name in ("region_bj", "region_sh", "test_doc", "ai_test"):
    tk, info = login(name)
    tokens[name] = tk
    print(f"登录 {name:12s} role={info['role']} region={info.get('regionCode')} name={info.get('realName')}")

line("1. 患者列表范围")
for name in ("test_doc", "region_bj", "region_sh", "ai_test"):
    st, body = call("/patient/page?pageNum=1&pageSize=50", tokens[name])
    if st == 200 and body.get("code") == 200:
        d = body["data"]
        names = [x["realName"] for x in d.get("list", [])]
        print(f"{name:12s} 总数={d['total']:3d}  患者={names}")
    else:
        print(f"{name:12s} HTTP {st} {body.get('msg')}")

line("2. 看板总览（患者总数 / 未处理预警 / 活跃顾问）")
for name in ("test_doc", "region_bj", "region_sh"):
    st, body = call("/dashboard/overview", tokens[name])
    if st == 200 and body.get("code") == 200:
        d = body["data"]
        print(f"{name:12s} 患者={d['totalPatients']:3d} 在管={d.get('onTrackPatients')} "
              f"结案={d.get('closedPatients')} 预警={d['unhandledAlerts']} 活跃顾问={d.get('activeConsultants')}")
    else:
        print(f"{name:12s} HTTP {st} {body.get('msg')}")

line("3. 医院对比 / 顾问排名范围")
for name in ("test_doc", "region_bj", "region_sh"):
    st, b1 = call("/dashboard/hospital-comparison", tokens[name])
    st2, b2 = call("/dashboard/consultant-rank", tokens[name])
    hs = [h["hospitalName"] for h in (b1.get("data") or [])] if b1.get("code") == 200 else ["<无权限>"]
    cs = [f"{c['consultantName']}({c['totalFollowups']})" for c in (b2.get("data") or [])] if b2.get("code") == 200 else ["<无权限>"]
    print(f"{name:12s} 医院={hs}")
    print(f"{'':12s} 顾问={cs}")

line("4. 随访记录范围")
for name in ("test_doc", "region_bj", "region_sh"):
    st, body = call("/followup/page?pageNum=1&pageSize=50", tokens[name])
    if st == 200 and body.get("code") == 200:
        print(f"{name:12s} 随访条数={body['data']['total']}")
    else:
        print(f"{name:12s} HTTP {st} {body.get('msg')}")

line("5. 越权：北京经理查上海患者 19 / 未分配患者 21 详情")
for pid in (19, 21, 2):
    st, body = call(f"/patient/{pid}", tokens["region_bj"])
    print(f"region_bj -> 患者{pid}: HTTP {st} code={body.get('code')} msg={body.get('msg')}")

line("6. 越权：上海经理查北京患者 2")
st, body = call("/patient/2", tokens["region_sh"])
print(f"region_sh -> 患者2: HTTP {st} code={body.get('code')} msg={body.get('msg')}")

line("7. 写操作与专属页面（区域经理应全部被拒）")
checks = [
    ("POST  /patient            新建患者", "/patient", "POST", {"realName": "越权测试", "phone": "13800009999", "hospitalId": 1}),
    ("PUT   /patient/2          编辑患者", "/patient/2", "PUT", {"realName": "张三改"}),
    ("POST  /patient/2/close    结案", "/patient/2/close", "POST", {"reason": "test"}),
    ("PUT   /alert/1/handle     处理预警", "/alert/1/handle", "PUT", {"handleRemark": "x"}),
    ("POST  /followup           登记随访", "/followup", "POST", {"patientId": 2, "followupType": 1, "contentSummary": "x"}),
    ("GET   /workbench/todo     工作台", "/workbench/todo", "GET", None),
    ("GET   /admin/user/page    账号管理", "/admin/user/page?pageNum=1", "GET", None),
    ("GET   /operation-log/page 操作日志", "/operation-log/page?pageNum=1", "GET", None),
    ("POST  /research/apply     科研申请", "/research/apply", "POST", {"purpose": "x", "fields": "a"}),
    ("POST  /user/register      注册账号", "/user/register", "POST", {"username": "evil_x", "password": "123456", "role": 4}),
]
for label, path, method, body in checks:
    st, resp = call(path, tokens["region_bj"], method, body)
    ok = "拒绝" if st in (401, 403) or resp.get("code") in (401, 403) else "!! 通过"
    print(f"{label:34s} HTTP {st} code={resp.get('code')} {ok}")

line("8. 区域经理自己区域内的读操作（应放行）")
for path in ("/alert/page?pageNum=1&pageSize=5", "/medical-record/page?pageNum=1&pageSize=5",
             "/scale-record/page?pageNum=1&pageSize=5", "/patient/2/phone"):
    st, body = call(path, tokens["region_bj"])
    total = (body.get("data") or {}).get("total") if isinstance(body.get("data"), dict) else body.get("data")
    print(f"{path:46s} HTTP {st} code={body.get('code')} data={str(total)[:40]}")

print("\n完成")
