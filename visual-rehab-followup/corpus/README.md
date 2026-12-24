# 语料资产（源文件 + 加工产物 + 生成脚本）

本目录是毕设知识库的**可复现语料包**：从官方原文 → 问答语料 → RAG chunk / 评测集，全链路都在这里，换机后不需要重新收集。

> 对应论文题目：《基于SpringBoot+RAG的视觉康复随访知识问答与依从性预警系统的设计与实现》

## 一、目录

```
corpus/
├─ README.md                        ← 本文件
├─ 语料来源清单与采集模板.md          ← 来源分级（A/B/C）、采集台账字段、引用规范
├─ 原始文件/                         ← 官方 .doc 原件（来自 www.gov.cn，归档留证）
│   ├─ 附件1-0～6岁儿童眼保健及视力检查服务内容示意图.doc
│   ├─ 附件2-0～6岁儿童眼保健及视力检查服务项目.doc
│   └─ 附件4-0～6岁儿童眼保健及视力检查健康指导要点.doc   ★核心
└─ 加工产物/
    ├─ 附件4_文字稿.md               ← 附件4 全文结构化文字稿（约 3000 字，按阶段/月龄）
    ├─ 附件4_问答语料_v1.csv         ← 55 条问答（49 条入知识库 + 6 条超范围拒答样本）
    ├─ build_qa.py                  ← 生成 附件4_问答语料_v1.csv（问答正文写死在脚本 rows 里）
    └─ build_chunks.py              ← 生成 kb_seed.jsonl（82 chunk）+ rag_eval_set.csv（76 条评测）
```

## 二、最终产物在哪（由 `build_chunks.py` 直接写入代码目录）

| 产物 | 路径 | 规模 | 用途 |
|---|---|---|---|
| 知识库 chunk | `backend/src/main/resources/corpus/kb_seed.jsonl` | 82 行 | 启动时 `CorpusBootstrap` 自动导入 `kb_chunks` 并做 embedding；也可后台「导入 JSONL」 |
| 评测集 | `backend/scripts/data/rag_eval_set.csv` | 76 条（表头+76） | `rag_eval.py` / `rag_judge_eval.py` 的检索与生成评测输入 |

82 个 chunk 的构成：

| doc_code | 来源 | chunk 数 | 说明 |
|---|---|---|---|
| `ATT4_QA_2021` | 附件4 问答语料 | 49 | 1 条问答 = 1 chunk，含 `qa_code / evidence / intent / risk_hint` |
| `ATT4_TEXT_2021` | 附件4 原文段落 | 11 | 阶段→普遍性/针对性→句群聚合，约 260–430 字/块 |
| `FAQ_PLATFORM_2025` | `schema_upgrade_v1.5.sql` 里的 22 条平台 FAQ | 22 | 覆盖遮盖时长/叶黄素/复查等附件4 没有的问题 |

76 条评测集：原题 49 + FAQ 覆盖 2（R01 遮盖时长→FAQ-01、R02 叶黄素→FAQ-12）+ 家长口语改写 21 + **应拒答 4**（R03 弱视复发与随访年限、R04 散瞳验光伤害、R05 白内障术后预后、R06 OK 镜）。

## 三、来源与引用口径（答辩/参考文献用）

- 唯一原文来源：《国家卫生健康委办公厅关于印发 0～6 岁儿童眼保健及视力检查服务规范（试行）的通知》（国卫办妇幼发〔2021〕11 号），2021-06-17
  - 页面：`https://www.gov.cn/zhengce/zhengceku/2021-06/24/content_5620637.htm`
  - 附件 4 文件名：`0～6岁儿童眼保健及视力检查健康指导要点`
- 原始 `.doc` 系从中国政府网附件下载，仅作来源归档；条文未改写，`附件4_文字稿.md` 只做了分段与小标题排版。
- 版权提醒：政府公开文件可合理引用；若系统公开上线，语料改为摘要式转述并标注出处。
- 文献线索（仅用于阈值合理性讨论，**未作为问答语料**）：见 `语料来源清单与采集模板.md` 第三节。

## 四、重新生成（可复现）

前置：已 clone 代码仓，`backend/docs/schema_upgrade_v1.5.sql` 存在（平台 FAQ 种子从该 SQL 里解析）。

```bash
cd visual-rehab-followup/corpus/加工产物
python -X utf8 build_chunks.py     # 需要 Python 3.8+
```

- 脚本用相对路径定位仓库根（`BASE_DIR/../..`），在任何机器、任何盘符都能跑。
- 输出前会打印 `chunks: 82 / ATT4_QA_2021 49 / ATT4_TEXT_2021 11 / FAQ_PLATFORM_2025 22 / eval cases: 76 refuse: 4`。
- 已用 sha256 校验：重跑后 `kb_seed.jsonl` 与 `rag_eval_set.csv` 与提交版本逐字节一致
  （`kb_seed.jsonl = 10056a34…fea158`，`rag_eval_set.csv = 56b1c6a8…fbdf68`）。
- 若只想改问答文本：编辑 `build_qa.py` 里的 `rows` → 生成 CSV → 再跑 `build_chunks.py`。
- 如果 `schema_upgrade_v1.5.sql` 里 FAQ 的 INSERT 语句格式被改动，`build_chunks.py` 解析 FAQ 的那段会失效，需要同步调整。

## 五、没入库的语料与补入方法（已知缺口）

**2026 年《弱视诊疗指南》**（国卫办医政函〔2026〕237 号，2026-07-13）与 **《中国儿童弱视防治专家共识（2021 年）》** 尚未入库：
- 原因：nhc.gov.cn 开启 WAF（curl 返回 412 动态校验），本机取不到原文；
- 换机/换网后可试：无痕浏览器直接开通知页 `https://www.nhc.gov.cn/yzygj/c100067/202607/c4a1c6f628fa45c29328db0671b68d57.shtml` 下载附件；或从《健康报》等公众号转载取文字版并核对发文号；或校园网 CNKI 下载 2021 共识；
- 补入方式（不用改代码）：切成与 `kb_seed.jsonl` 相同的字段（见下）→ 管理后台「RAG 知识库 → 导入 JSONL」→ 或追加到 `kb_seed.jsonl` 后点「重建向量索引」；
- 补库后重跑 `rag_eval.py` / `rag_judge_eval.py`：4 条应拒答用例（散瞳验光、弱视复发、白内障术后预后、OK 镜）应部分转为命中。

chunk 字段（JSONL 每行一个对象）：

```json
{"doc_code":"...", "chunk_no":1, "chunk_type":"qa|paragraph", "qa_code":"...", "question":"...",
 "content":"...", "evidence":"原文依据引句", "stage":"婴儿期", "age_range":"3～12月龄",
 "age_min_months":3, "age_max_months":12, "intent":"...", "risk_hint":"健康指导|需就医/转诊",
 "disease_tags":["弱视"], "source_title":"...", "source_url":"...", "doc_meta":{...}}
```

## 六、引用/写论文时的写法

- 正文语料出处：国家卫生健康委办公厅. 0～6 岁儿童眼保健及视力检查服务规范（试行）：附件 4 健康指导要点[Z]. 国卫办妇幼发〔2021〕11 号, 2021.
- 评测集/知识库规模写：3 个来源文档、82 个 chunk（问答 49 + 原文段落 11 + 平台 FAQ 22），评测集 76 条（含 21 条口语改写、4 条应拒答）。
- 如引用 `语料来源清单与采集模板.md` 中提到的 2026 指南，只有在拿到原文并入库后才能写成"已纳入知识库"，否则只能写"待纳入（本版局限）"。
