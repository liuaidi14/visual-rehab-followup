# -*- coding: utf-8 -*-
"""把附件4 问答语料 / 文字稿 / 平台 FAQ(22条种子) 转成 RAG 知识库 chunk JSONL 与评测集。

产物（直接写入毕设代码仓库）：
  backend/src/main/resources/corpus/kb_seed.jsonl
  backend/scripts/data/rag_eval_set.csv

口径：
  - 附件4 的 6 条“超范围拒答”样本不进知识库；其中 R01/R02 已被平台 FAQ 覆盖（应命中 FAQ），
    其余 4 条作为“应拒答”评测用例，若之后补入 2026 弱视指南则重跑评测看是否转为命中。
  - 每条 chunk 带：文档来源、阶段、月龄段、年龄上下界、意图、风险提示、原文依据。
"""
import csv
import json
import os
import re

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(BASE_DIR, "..", ".."))
OUT_JSONL = os.path.join(REPO, "backend", "src", "main", "resources", "corpus", "kb_seed.jsonl")
OUT_EVAL = os.path.join(REPO, "backend", "scripts", "data", "rag_eval_set.csv")
FAQ_SQL = os.path.join(REPO, "backend", "docs", "schema_upgrade_v1.5.sql")

SOURCE_ORG = "国家卫生健康委办公厅"
SOURCE_URL = "https://www.gov.cn/zhengce/zhengceku/2021-06/24/content_5620637.htm"
PUBLISH_DATE = "2021-06-17"
ATT4_TITLE = "0～6岁儿童眼保健及视力检查健康指导要点（附件4）"

STAGE_AGE = {
    "新生儿期": (0, 1),
    "婴儿期": (3, 12),
    "幼儿期": (18, 36),
    "学龄前期": (48, 72),
    "导语": (0, 72),
}

AGE_RANGE_MAP = [
    ("0～1月龄", 0, 1),
    ("0～6岁通用", 0, 72),
    ("生后4～6周", 0, 2),
    ("孕期～新生儿", 0, 1),
    ("3、6、8、12月龄", 3, 12),
    ("3～12月龄", 3, 12),
    ("18～36月龄", 18, 36),
    ("4～6岁", 48, 72),
    ("婴儿", 3, 12),
    ("新生儿", 0, 1),
]

DISEASE_KEYS = [
    ("弱视", "弱视"),
    ("斜视", "斜视"),
    ("近视", "近视"),
    ("远视储备", "近视"),
    ("屈光不正", "近视"),
    ("白内障", "先天性白内障"),
    ("早产", "早产儿眼底"),
    ("低出生体重", "早产儿眼底"),
]


def parse_age(stage: str, age_range: str):
    for key, lo, hi in AGE_RANGE_MAP:
        if age_range and key in age_range:
            return lo, hi
    return STAGE_AGE.get(stage, (0, 72))


def disease_tags(text: str) -> str:
    found = []
    for key, tag in DISEASE_KEYS:
        if key in text and tag not in found:
            found.append(tag)
    return ",".join(found)


def load_qa():
    path = os.path.join(BASE_DIR, "附件4_问答语料_v1.csv")
    rows = list(csv.DictReader(open(path, encoding="utf-8-sig")))
    in_scope, refused = [], []
    for r in rows:
        if r["qa_id"].startswith("R") or r["意图"] == "超范围拒答" or r["阶段"] == "跨阶段":
            refused.append(r)
        else:
            in_scope.append(r)
    return in_scope, refused


def qa_chunks(rows):
    out = []
    for i, r in enumerate(rows, 1):
        lo, hi = parse_age(r["阶段"], r["月龄段"])
        content = f"问：{r['问题']}\n答：{r['答案']}"
        out.append({
            "doc_code": "ATT4_QA_2021",
            "title": ATT4_TITLE + "·问答语料",
            "source_org": SOURCE_ORG,
            "source_url": SOURCE_URL,
            "publish_date": PUBLISH_DATE,
            "chunk_no": i,
            "chunk_type": "qa",
            "qa_code": r["qa_id"],
            "faq_question": "",
            "question": r["问题"],
            "content": content,
            "evidence": r["原文依据"],
            "stage": r["阶段"],
            "age_range": r["月龄段"],
            "age_min_months": lo,
            "age_max_months": hi,
            "intent": r["意图"],
            "risk_hint": r["风险提示"],
            "disease_tags": disease_tags(r["问题"] + r["答案"]),
            "source_title": "《0～6岁儿童眼保健及视力检查健康指导要点（附件4）》问答语料",
        })
    return out


def _clean_md(text: str) -> str:
    text = text.replace("**", "").strip()
    text = re.sub(r"^[-*]\s+", "", text)
    text = re.sub(r"\s+", " ", text)
    return text.strip()


def paragraph_chunks():
    path = os.path.join(BASE_DIR, "附件4_文字稿.md")
    lines = open(path, encoding="utf-8").read().splitlines()

    sections = []  # (phase, sub, [blocks])
    phase, sub = "", ""
    blocks = []

    current = None
    for raw in lines:
        line = raw.rstrip()
        s = line.strip()
        if not s or s == "---" or s.startswith(">"):
            if blocks and current is not None:
                current[2].append(" ".join(blocks))
                blocks = []
            continue
        if s.startswith("# ") or s.startswith("## 整理备注"):
            if blocks and current is not None:
                current[2].append(" ".join(blocks))
                blocks = []
            if s.startswith("## 整理备注"):
                current = None
            continue
        if s.startswith("## "):
            if blocks and current is not None:
                current[2].append(" ".join(blocks))
                blocks = []
            phase = s[3:].strip()
            sub = ""
            current = [phase, sub, []]
            sections.append(current)
            continue
        if s.startswith("### "):
            if blocks and current is not None:
                current[2].append(" ".join(blocks))
                blocks = []
            sub = s[4:].strip()
            current = [phase, sub, []]
            sections.append(current)
            continue
        if current is None:
            continue
        cleaned = _clean_md(s)
        if not cleaned:
            continue
        blocks.append(cleaned)
    if blocks and current is not None:
        current[2].append(" ".join(blocks))

    chunks = []
    idx = 0
    for phase, sub, blks in sections:
        if phase.startswith("整理备注"):
            continue
        phase_short = re.sub(r"（.*?）", "", phase).strip()
        phase_short = re.sub(r"^[0-9]+[.、]\s*", "", phase_short).strip()
        lo_hi = STAGE_AGE.get(phase_short, (0, 72))
        if phase_short == "导语":
            lo_hi = (0, 72)
        buf = []
        buf_len = 0

        def flush_para():
            nonlocal idx, buf, buf_len
            if not buf:
                return
            idx += 1
            text = " ".join(buf)
            sub_short = re.sub(r"^[0-9.]+\s*", "", sub)
            prefix = f"【{phase_short}" + (f"·{sub_short}" if sub else "") + "】"
            stage_label = phase_short if phase_short != "导语" else "导语"
            chunks.append({
                "doc_code": "ATT4_TEXT_2021",
                "title": ATT4_TITLE + "·原文文字稿",
                "source_org": SOURCE_ORG,
                "source_url": SOURCE_URL,
                "publish_date": PUBLISH_DATE,
                "chunk_no": idx,
                "chunk_type": "paragraph",
                "qa_code": "",
                "faq_question": "",
                "question": "",
                "content": prefix + text,
                "evidence": "附件4原文段落",
                "stage": stage_label if stage_label in STAGE_AGE else phase_short,
                "age_range": phase,
                "age_min_months": lo_hi[0],
                "age_max_months": lo_hi[1],
                "intent": "规范要点",
                "risk_hint": "健康指导",
                "disease_tags": disease_tags(text),
                "source_title": "《0～6岁儿童眼保健及视力检查健康指导要点（附件4）》原文",
            })
            buf, buf_len = [], 0

        for b in blks:
            if buf and buf_len + len(b) > 430:
                flush_para()
            buf.append(b)
            buf_len += len(b)
            if buf_len >= 260:
                flush_para()
        flush_para()
    return chunks


def faq_chunks():
    sql = open(FAQ_SQL, encoding="utf-8").read()
    pattern = re.compile(
        r"CALL\s+seed_faq\((\d+),\s*'((?:[^']|'')*)',\s*'((?:[^']|'')*)',\s*'((?:[^']|'')*)',\s*(\d+)\);",
        re.S,
    )
    cat_name = {1: "训练方案", 2: "用眼生活", 3: "心理与家庭", 4: "事务办理"}
    out = []
    n = 0
    for m in pattern.finditer(sql):
        cat = int(m.group(1))
        q = m.group(2).replace("''", "'").strip()
        ans = m.group(4).replace("''", "'").replace("\\n", "\n").strip()
        n += 1
        risk = "需就医/转诊" if any(k in ans for k in ("医生", "医院", "处方药", "就诊", "停药")) else "健康指导"
        out.append({
            "doc_code": "FAQ_PLATFORM_2025",
            "title": "平台视觉康复常见问题（运营维护）",
            "source_org": "平台知识库（运营整理，非指南原文）",
            "source_url": "",
            "publish_date": "2025-12-01",
            "chunk_no": n,
            "chunk_type": "qa",
            "qa_code": f"FAQ-{n:02d}",
            "faq_question": q,
            "question": q,
            "content": f"问：{q}\n答：{ans}",
            "evidence": "平台知识库 FAQ 整理（非指南原文）",
            "stage": "通用",
            "age_range": "0～6岁通用",
            "age_min_months": 0,
            "age_max_months": 72,
            "intent": cat_name.get(cat, "其他"),
            "risk_hint": risk,
            "disease_tags": disease_tags(q + ans),
            "source_title": "平台视觉康复 FAQ（运营维护）",
        })
    return out


# 21 条家长口语改写 → 预期命中的附件4 qa_code
PARAPHRASES = [
    ("刚出生的宝宝眼睛能看见东西吗", "N01"),
    ("孩子不同年龄视力能发育到多少算正常", "N05"),
    ("早产儿第一次做眼底检查是什么时候", "N08"),
    ("一岁以内的宝宝能不能看手机和平板", "I02"),
    ("远视储备是什么意思，储备不够会怎么样", "I03"),
    ("三岁的孩子多久查一次视力", "T01"),
    ("幼儿园小朋友可以玩手机电脑吗", "T04"),
    ("幼儿每天要在户外活动多长时间", "T05"),
    ("体检说可疑弱视，弱视到底是什么，能治好吗", "T10"),
    ("幼儿园大班孩子每年要查几次眼睛", "P01"),
    ("5岁孩子视力到0.8算正常吗", "P02"),
    ("两只眼睛视力差多少要当心", "P03"),
    ("上学前的孩子一天能看多久动画片", "P06"),
    ("保护视力的20-20-20法则是什么", "P07"),
    ("每天户外两小时为什么能预防近视", "P08"),
    ("孩子总眯着眼、揉眼睛、看远处不清楚怎么办", "P12"),
    ("怎么帮孩子把远视储备保住", "P13"),
    ("6岁才发现弱视还来得及治疗吗", "P16"),
    ("孩子斜视是不是只影响外观", "P17"),
    ("新生儿眼屎很多而且是脓性的，严重吗", "N11"),
    ("婴儿几个月要做眼保健和视力检查", "I01"),
]


def main():
    in_scope, refused = load_qa()
    chunks = qa_chunks(in_scope) + paragraph_chunks() + faq_chunks()
    # 重编号全文 chunk_no 保证每文档内唯一
    per_doc = {}
    docs = {}
    for c in chunks:
        per_doc[c["doc_code"]] = per_doc.get(c["doc_code"], 0) + 1
        c["chunk_no"] = per_doc[c["doc_code"]]
        docs.setdefault(c["doc_code"], {
            "doc_code": c["doc_code"], "title": c["title"], "source_org": c["source_org"],
            "source_url": c["source_url"], "publish_date": c["publish_date"],
            "chunk_count": 0,
        })
        docs[c["doc_code"]]["chunk_count"] += 1

    os.makedirs(os.path.dirname(OUT_JSONL), exist_ok=True)
    os.makedirs(os.path.dirname(OUT_EVAL), exist_ok=True)
    with open(OUT_JSONL, "w", encoding="utf-8", newline="\n") as f:
        for c in chunks:
            c["doc_meta"] = {k: v for k, v in docs[c["doc_code"]].items() if k != "chunk_count"}
            f.write(json.dumps(c, ensure_ascii=False) + "\n")

    # ---------------- 评测集 ----------------
    cases = []
    for r in in_scope:
        cases.append((r["问题"], "qa", r["qa_id"], 0, r["阶段"], "original"))
    faq_map = {"R01": "FAQ-01", "R02": "FAQ-12"}
    for r in refused:
        if r["qa_id"] in faq_map:
            cases.append((r["问题"], "faq", faq_map[r["qa_id"]], 0, "FAQ覆盖", "faq-cover"))
        else:
            cases.append((r["问题"], "none", "", 1, "拒答", "refuse"))
    for q, code in PARAPHRASES:
        cases.append((q, "qa", code, 0, "口语改写", "paraphrase"))

    with open(OUT_EVAL, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["case_id", "question", "expected_type", "expected_code", "should_refuse", "category", "source"])
        for i, (q, typ, code, refuse, cat, src) in enumerate(cases, 1):
            w.writerow([f"E{i:03d}", q, typ, code, refuse, cat, src])

    print("chunks:", len(chunks))
    for k, d in docs.items():
        print("  ", k, d["chunk_count"])
    print("eval cases:", len(cases), "refuse:", sum(1 for c in cases if c[3]))
    print("written:", OUT_JSONL)
    print("written:", OUT_EVAL)


if __name__ == "__main__":
    main()
