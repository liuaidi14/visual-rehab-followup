# -*- coding: utf-8 -*-
"""RAG 检索消融评测。

测什么：
  1) 五种模式的消融对比：lexical / dense / hybrid / hybrid_rewrite / full
     指标：Recall@1、Recall@3、MRR、nDCG@3、误拒率（应答却拒答）、拒答准确率（应拒答）
  2) 在 hybrid 模式下扫描 min-score（0.35~0.60），输出阈值—召回权衡表，用于校准 ai.rag.min-score
  3) 结果写入 backend/docs/eval/rag_eval_report.md

运行前置：后端 8080 启动；kb.vector.enabled=true（Docker 起 pgvector）且配置了 DASHSCOPE_API_KEY；
管理员账号通过环境变量 ADMIN_USER（默认 admin）/ ADMIN_PASS（默认 123456）传入；
也可以设置 MODES=hybrid 只跑一种模式。

用法：python -X utf8 backend/scripts/rag_eval.py
"""
import csv
import json
import math
import os
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ.get("BASE", "http://127.0.0.1:8080")
HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data", "rag_eval_set.csv")
REPORT = os.path.join(HERE, "..", "docs", "eval", "rag_eval_report.md")
ADMIN_USER = os.environ.get("ADMIN_USER", "admin")
ADMIN_PASS = os.environ.get("ADMIN_PASS", "123456")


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


def search(token, query, mode, top_k=3, min_score=None):
    payload = {"query": query, "mode": mode, "topK": top_k}
    if min_score is not None:
        payload["minScore"] = min_score
    st, body = call("/ai/kb/search", token, "POST", payload)
    if st != 200 or body.get("code") != 200:
        raise RuntimeError(f"search 失败 {st} {body}")
    return body["data"]


def load_cases():
    with open(DATA, encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    return [{
        "id": r["case_id"],
        "question": r["question"],
        "expected_code": r["expected_code"],
        "should_refuse": r["should_refuse"] == "1",
        "category": r["category"],
    } for r in rows]


def eval_mode(token, cases, mode):
    n_answer = 0
    n_refuse = 0
    hit1 = hit3 = 0
    mrr = 0.0
    ndcg = 0.0
    false_refuse = 0
    correct_refuse = 0
    t0 = time.time()
    for c in cases:
        d = search(token, c["question"], mode, top_k=3)
        codes = [h.get("qaCode") for h in (d.get("chunks") or [])]
        hit_flag = bool(d.get("hit"))
        if c["should_refuse"]:
            n_refuse += 1
            if not hit_flag:
                correct_refuse += 1
            continue
        n_answer += 1
        if not hit_flag:
            false_refuse += 1
            continue
        try:
            rank = codes.index(c["expected_code"]) + 1
        except ValueError:
            rank = 0
        if rank == 1:
            hit1 += 1
        if 1 <= rank <= 3:
            hit3 += 1
            mrr += 1.0 / rank
            ndcg += 1.0 / math.log2(rank + 1)
    elapsed = time.time() - t0
    return {
        "mode": mode,
        "answer_total": n_answer,
        "recall@1": hit1 / max(1, n_answer),
        "recall@3": hit3 / max(1, n_answer),
        "mrr": mrr / max(1, n_answer),
        "ndcg@3": ndcg / max(1, n_answer),
        "false_refuse_rate": false_refuse / max(1, n_answer),
        "refuse_total": n_refuse,
        "refuse_accuracy": correct_refuse / max(1, n_refuse),
        "seconds": elapsed,
    }


def sweep_threshold(token, cases, mode, thresholds):
    rows = []
    for th in thresholds:
        hit3 = 0
        false_refuse = 0
        n_answer = 0
        correct_refuse = 0
        n_refuse = 0
        for c in cases:
            d = search(token, c["question"], mode, top_k=3, min_score=th)
            codes = [h.get("qaCode") for h in (d.get("chunks") or [])]
            if c["should_refuse"]:
                n_refuse += 1
                if not d.get("hit"):
                    correct_refuse += 1
                continue
            n_answer += 1
            if not d.get("hit"):
                false_refuse += 1
                continue
            if c["expected_code"] in codes:
                hit3 += 1
        rows.append({
            "threshold": th,
            "recall@3": hit3 / max(1, n_answer),
            "false_refuse_rate": false_refuse / max(1, n_answer),
            "refuse_accuracy": correct_refuse / max(1, n_refuse),
        })
    return rows


def fmt_pct(v):
    return f"{v * 100:.1f}%"


def main():
    token = login(ADMIN_USER, ADMIN_PASS)
    cases = load_cases()
    n_answer = sum(1 for c in cases if not c["should_refuse"])
    n_refuse = len(cases) - n_answer
    print(f"用例 {len(cases)} 条：应回答 {n_answer}，应拒答 {n_refuse}")

    # 探测环境：向量库是否启用
    probe = search(token, cases[0]["question"], "dense")
    if probe.get("degraded") and "no_vector" in (probe.get("degradeReasons") or []):
        raise SystemExit("向量库不可用（no_vector）：请先 docker compose up -d 并把 kb.vector.enabled=true，重启后端后再评测")
    if probe.get("refuseReason") == "no_vector":
        raise SystemExit("向量库不可用（no_vector）：无法运行 RAG 评测")

    modes = [m.strip() for m in os.environ.get("MODES", "lexical,dense,hybrid,hybrid_rewrite,full").split(",") if m.strip()]
    results = []
    for m in modes:
        print(f"评估模式 {m} ...")
        results.append(eval_mode(token, cases, m))
        r = results[-1]
        print(f"  R@1={fmt_pct(r['recall@1'])} R@3={fmt_pct(r['recall@3'])} MRR={r['mrr']:.3f} "
              f"nDCG@3={r['ndcg@3']:.3f} 误拒={fmt_pct(r['false_refuse_rate'])} 拒答准={fmt_pct(r['refuse_accuracy'])}")

    thresholds = [0.35, 0.40, 0.45, 0.50, 0.55, 0.60]
    print("hybrid 阈值扫描 ...")
    sweep = sweep_threshold(token, cases, "hybrid", thresholds)
    for row in sweep:
        print(f"  min-score={row['threshold']:.2f} R@3={fmt_pct(row['recall@3'])} "
              f"误拒={fmt_pct(row['false_refuse_rate'])} 拒答准={fmt_pct(row['refuse_accuracy'])}")

    os.makedirs(os.path.dirname(REPORT), exist_ok=True)
    lines = []
    lines.append("# RAG 检索评测报告")
    lines.append("")
    lines.append(f"- 生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}")
    lines.append(f"- 评测集：`backend/scripts/data/rag_eval_set.csv`，共 {len(cases)} 条（应回答 {n_answer} / 应拒答 {n_refuse}）")
    lines.append("- 指标说明：Recall@1/3 为应回答用例命中预期 chunk 的比例（未命中/误拒计 0）；MRR、nDCG@3 同；"
                 "误拒率=应回答却拒答占比；拒答准确率=应拒答用例被判拒答的比例。")
    lines.append("")
    lines.append("## 1. 检索模式消融")
    lines.append("")
    lines.append("| 模式 | Recall@1 | Recall@3 | MRR | nDCG@3 | 误拒率 | 拒答准确率 | 用时(s) |")
    lines.append("|---|---|---|---|---|---|---|---|")
    for r in results:
        lines.append(f"| {r['mode']} | {fmt_pct(r['recall@1'])} | {fmt_pct(r['recall@3'])} | {r['mrr']:.3f} | "
                     f"{r['ndcg@3']:.3f} | {fmt_pct(r['false_refuse_rate'])} | {fmt_pct(r['refuse_accuracy'])} | {r['seconds']:.1f} |")
    lines.append("")
    lines.append("## 2. min-score 阈值扫描（hybrid 模式）")
    lines.append("")
    lines.append("| min-score | Recall@3 | 误拒率 | 拒答准确率 |")
    lines.append("|---|---|---|---|")
    for row in sweep:
        lines.append(f"| {row['threshold']:.2f} | {fmt_pct(row['recall@3'])} | {fmt_pct(row['false_refuse_rate'])} | {fmt_pct(row['refuse_accuracy'])} |")
    lines.append("")
    lines.append("## 3. 结论与口径")
    lines.append("")
    lines.append("- `min-score` 以“误拒率不显著升高”为前提，取 Recall@3 与拒答准确率折中点；选定值需同步写入 `application.yml` 的 `ai.rag.min-score`。")
    lines.append("- 应拒答用例为附件4未覆盖且平台 FAQ 亦未覆盖的问题（散瞳验光伤害、弱视复发随访、白内障术后预后、OK镜）；补入《弱视诊疗指南（2026年版）》后需重跑本评测。")
    lines.append("- `full` 依赖 DashScope `gte-rerank-v2`；若重排不可用会退化 RRF 并在响应 `degraded` 标记，表中结果即为退化后的表现。")
    lines.append("- `hybrid_rewrite` / `full` 的改写仅当 base 向量最高分 < trigger-score(0.55) 时触发，减少不必要的 LLM 调用。")
    lines.append("")
    with open(REPORT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print(f"\n报告已写入: {os.path.normpath(REPORT)}")


if __name__ == "__main__":
    main()
