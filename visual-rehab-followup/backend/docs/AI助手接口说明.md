# AI 助手 · 接口与接入说明（v1.8 修订）

> **v1.8 说明**：本文档前半部分为早期「精神康复/FAQ 兜底」版本的历史记录（"13 条内置知识库""学习/生活/心理/事务"等表述已过时）。
> 当前实现请看文末 **「八、v1.8 RAG 模式（Spring AI + pgvector）接口契约」** 与 `需求对齐_v1.8.md`。

## 一、模块定位（历史口径）

面向精神康复患者的 AI 对话助手，覆盖需求中的四个话题：**学习 / 生活 / 心理 / 事务办理指引**，支持多轮对话、知识库检索、转人工。

设计上做成了 **可插拔双通道**：

| 通道 | 触发条件 | 说明 |
|---|---|---|
| 阿里百炼（DashScope，OpenAI 兼容模式） | 配置了 `DASHSCOPE_API_KEY` | 模型默认 `qwen-plus`，可改 `qwen-turbo`（更便宜）或 `qwen-max`（更强） |
| 本地知识库 | 未配置 Key，或百炼调用失败 | 13 条内置标准问答 + 话题兜底话术，保证功能可跑通 |

> 目的：开发和演示阶段没有 Key 也能用；生产只需灌一个环境变量，无需改代码。

## 二、配置

`application.yml`：

```yaml
ai:
  enabled: true                                   # 总开关
  api-key: ${DASHSCOPE_API_KEY:}                  # 为空即走本地知识库
  base-url: ${DASHSCOPE_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}
  model: ${DASHSCOPE_MODEL:qwen-plus}
  temperature: 0.7
  max-tokens: 900
  timeout-seconds: 60
  history-turns: 10                               # 携带最近 10 轮上下文
  faq-top: 3                                      # 检索增强召回条数
```

启用大模型：

```bash
export DASHSCOPE_API_KEY=sk-xxxxxxxx
```

启动后 `GET /ai/status` 的 `mode` 会从 `local` 变为 `bailian`。

## 三、接口清单

### 3.1 对话

**POST `/ai/chat`**

| 字段 | 必填 | 说明 |
|---|---|---|
| conversationId | 否 | 为空则新建会话；传入则续聊 |
| content | 是 | 单条不超过 1000 字 |
| patientId | 否 | 顾问/医生代患者咨询时传；患者本人登录会自动关联自己的档案 |

返回：

```json
{
  "conversationId": 3,
  "reply": "……",
  "topic": 3, "topicName": "心理",
  "source": "local",          // bailian / local / rule
  "mode": "local",            // 当前运行模式
  "risk": false,              // 是否命中自伤/自杀风险
  "suggestTransfer": false,
  "references": ["最近总是睡不着，怎么办？"],
  "costMs": 323,
  "messageCount": 2
}
```

**GET `/ai/status`** —— 查看当前模式、模型名、知识库条数。

### 3.1.1 流式对话

**POST `/ai/chat/stream`**（`Content-Type: application/json`，响应 `text/event-stream`）

请求体与 `/ai/chat` 完全一致。事件协议：

```
event: meta
data: {"conversationId":18,"userMessageId":38,"topic":3,"topicName":"心理","mode":"local","risk":false}

event: delta
data: {"text":"睡眠问题在康复期很常见，可以先从这几"}

event: delta
data: {"text":"步做起：\n1. 固定作息：..."}

event: done
data: {"replyMessageId":39,"source":"local","references":["最近总是睡不着，怎么办？"],"suggestTransfer":false,"messageCount":2,"costMs":284}
```

- `data` 一律是 JSON **字符串**：SSE 的 data 行不能含裸换行，走 JSON 序列化后换行变成 `\n` 转义，前端 `JSON.parse` 后还原；
- 出错时下发 `event: error`，`data: {"message":"..."}`；
- 命中危机词时只下发 `delta` 一次（固定话术整段），`done.suggestTransfer=true`；
- 本地模式没有真实流，服务端按 18 字一段、每段 15ms 模拟打字效果，前端交互与线上一致；
- 用 `fetch` + `ReadableStream` 消费（`EventSource` 只支持 GET，不适合带 body）。

### 3.2 会话管理

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/ai/conversations` | 我的会话列表，支持 `topic` / `status` / `keyword` / `userId`(管理员) |
| GET | `/ai/conversation/{id}` | 会话详情 |
| GET | `/ai/conversation/{id}/messages` | 消息历史（时间正序） |
| DELETE | `/ai/conversation/{id}` | 删除会话（连带消息逻辑删除），仅本人或管理员 |
| PUT | `/ai/conversation/{id}/transfer` | 转人工，body 可传 `reason` |
| PUT | `/ai/conversation/{id}/transfer/handle` | 标记转人工已跟进（顾问处理后从工作台待办移除），患者本人不可调用 |
| PUT | `/ai/conversation/{id}/close` | 结束会话，结束后不能再发消息 |

### 3.3 知识库管理（管理员，role=4）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/ai/faq/page` | 分页查询，支持 `category` / `status` / `keyword` |
| GET | `/ai/faq/{id}` | 详情 |
| POST | `/ai/faq` | 新增 |
| PUT | `/ai/faq/{id}` | 编辑 |
| DELETE | `/ai/faq/{id}` | 删除 |

新增的知识库条目**立即生效**（本地检索不做缓存），可在会话中验证。

## 四、安全设计（精神康复场景的关键）

### 4.1 危机识别护栏

`CrisisGuard` 在调用大模型**之前**先扫一遍用户输入，分两层：

- **直接命中**（27 个）：`自杀 / 轻生 / 不想活 / 想死 / 结束生命 / 割腕 / 跳楼 / 吞药 / 自残`，
  以及患者更常用的委婉说法 `结束这一切 / 了结自己 / 活够了 / 离开这个世界 / 不想存在` 等
- **语境依赖**（8 个）：`撑不下去 / 熬不下去 / 没意义了` 等，单独出现可能只是抱怨，
  只有**同一分句内**同时出现 `我 / 自己 / 人生 / 活着` 才判为风险
  （「我真的撑不下去了」→ 命中；「这份工作撑不下去了，我想辞职」→ 不命中）
- **否定词回看**：`没有 / 不想 / 从不` 等出现在风险词前 5 字内，判定为否认风险，不误报
  （实测「我没有自杀的想法，只是最近比较累」→ `risk=false`）

> 关键词只是兜底，不能替代医生的自杀风险评估量表。真实部署时应与量表得分、随访记录联动。

命中后：

1. **不走大模型**，返回固定话术（`source=rule`），避免措辞不稳定或给出不当建议；
2. 话术包含全国心理援助热线 `12356`、北京心理危机干预中心 `010-82951332`、急救 `120`；
3. 会话自动置为「已转人工」（`status=2`），`transfer_reason` 记录原因；
4. 写一条 `alert_records`：`alert_type=3`、`alert_level=3`（紧急），顾问后台可见；
   同一患者 2 小时内不重复生成，避免刷屏。

### 4.2 System Prompt 边界

明确写死：不是医生、不做诊断、不建议加减停药、不提供任何自伤方法、不讨论政治宗教色情、不做道德劝说。
涉及药物/诊断/法律问题一律引导「这个需要你的医生判断」并建议转人工。

### 4.3 隐私

- 送给模型的用户背景只含 `主要诊断 / 随访状态 / 依从性 / 下次随访日期`，**不含姓名、手机号、身份证**；
- 风险消息不进多轮历史（`ai_messages.risk=1` 被排除），避免把危机表达当普通上下文反复"分析"。

## 五、数据隔离

| 角色 | 可见范围 |
|---|---|
| 患者(1) | 自己的会话 |
| 随访顾问(2) | 自己名下患者（`patients.current_consultant_id`）的会话 |
| 医生(3) | 自己名下患者（`patients.current_doctor_id`）的会话 |
| 管理员(4) | 全部，并可按 `userId` 筛选 |

越权访问返回 `{"code":500,"msg":"无权访问该会话"}`（实测用户 2 访问用户 1 的会话被拦截）。

## 六、已验证场景

| 用例 | 输入 | 结果 |
|---|---|---|
| 多轮对话 | 失眠 → 续问停药 | 同一 `conversationId`，话题从「心理」顺延，命中对应 FAQ |
| 话题分类 | 停药 / 复诊 / 复学 / 运动 / 忘记密码 | 心理 / 事务办理 / 学习 / 生活 / 事务办理 |
| 未命中兜底 | 「你们系统用的什么框架」 | 走话题兜底话术 + 引导补充细节或转人工 |
| 危机干预 | 「不想活了，想结束生命」 | `risk=true`，热线话术，状态转 2，生成 level=3 预警 |
| 否定不误报 | 「我没有自杀的想法」 | `risk=false` |
| 降级 | 配置无效 Key | 百炼返回 401 → 日志 WARN → 自动本地回答，耗时 323ms，前端无感知 |
| 权限 | 用户 2 访问用户 1 会话 | 拦截 |
| 知识库 | 管理员新增 FAQ 后立即提问 | 立刻命中新条目 |
| 会话操作 | 转人工 / 结束 / 删除 / 结束后发消息 | 全部符合预期 |

## 七、成本参考（阿里百炼按量计费）

`qwen-plus` 单轮对话（system + 检索 + 10 轮历史）约 800~1500 输入 token、200~400 输出 token。
按 2 万患者、人均每周 2 次对话估算，月消耗在百元级；`qwen-turbo` 可再降约 80%。
`ai_messages` 已记录 `prompt_tokens / completion_tokens / cost_ms`，可直接做用量统计与配额控制。


---

## 八、v1.8 RAG 模式（Spring AI + pgvector）接口契约

### 8.1 运行模式与 `source` 取值

| `ai.engine` / 配置 | 行为 | `source` |
|---|---|---|
| `spring-ai`（默认）+ `kb.vector.enabled=true` + Key + 向量库可用 | RAG 主链路：混合检索 → 阈值拒答 → 闭卷生成 → 引用落库 | 命中生成 `rag`；拒答 `rule`；风险拦截 `rule` |
| RAG 不可用（未起 PG / 无 Key / 检索异常） | 回退旧链路：关键词 FAQ + `qwen-plus`/本地兜底 | `bailian` / `local` / `rule` |
| `ai.engine=bailian` | 生成走旧 `BailianClient`（RAG 检索仍可工作，生成结果 `source=rag`） | 同上 |

`GET /ai/status` 返回：`enabled, mode, model, engine, faqCount, ragEnabled, vectorEnabled, kbChunks, modeText`。

### 8.2 对话接口新增字段

`POST /ai/chat` 响应 `data`：

```json
{
  "conversationId": 12, "userMessageId": 101, "replyMessageId": 102,
  "reply": "遮盖时长由医生按年龄和弱视程度定……[1]",
  "topic": 1, "topicName": "训练方案",
  "source": "rag", "mode": "bailian",
  "risk": false, "suggestTransfer": false,
  "references": ["遮盖训练每天要戴多久？"],
  "citations": [
    {"chunkId": 51, "citeIndex": 1, "title": "遮盖训练每天要戴多久？",
     "sourceTitle": "平台视觉康复 FAQ（运营维护）", "snippet": "问：遮盖训练每天要戴多久？ 答：……",
     "score": 0.8123, "origin": "dense", "cited": true}
  ],
  "costMs": 1830, "messageCount": 2
}
```

- `references` 保留旧的 `string[]`（命中片段标题），`citations` 为新的引用溯源结构；`citeIndex` 与正文 `[n]` 对应，`cited` 表示模型是否实际引用（未引用的召回片段也保留为 `cited=false`，用于统计召回→采纳率）。
- 拒答（知识库未收录）：`source="rule"`、`references=[]`、`citations=[]`，正文为固定拒答话术 + 建议咨询医生/转人工；`GET /ai/rag` 日志中 `hit=0`、`refuseReason=below_threshold|none`。
- 风险命中仍优先于检索：`risk=true`、自动转人工与 `alert_records(type=3, level=3, rule_code=CRISIS_GUARD)`，不调用 embedding/LLM。

SSE `POST /ai/chat/stream`：事件不变（`meta / delta / done / error`），`done.data` 新增 `citations`：

```json
{"replyMessageId":102,"source":"rag","references":["…"],"citations":[{"chunkId":51,"citeIndex":1,"title":"…","sourceTitle":"…","snippet":"…","score":0.8123,"origin":"dense","cited":true}],"suggestTransfer":false,"messageCount":2,"costMs":1830}
```

流式降级修复：若模型在已输出部分 `delta` 后中断，不再拼接本地答案，改为 `event: error` `data:{"message":"生成回复失败：生成中断，请重试"}`。

### 8.3 历史消息（刷新后引用不丢）

`GET /ai/conversation/{id}/messages` 的 `AiMessageVO` 新增 `citations`（由 `ai_message_references` 还原）与 `costMs`；旧字段不变。

### 8.4 反馈

`POST /ai/message/{id}/feedback`（需登录，会校验会话可见性）

```json
{"rating": -1, "tags": "答非所问,不够具体", "remark": "想要的是遮盖时长而不是怎么劝孩子"}
```

`rating` 仅 `1`（有帮助）/ `-1`（没帮助）；同一用户重复提交覆盖旧值；落表 `ai_answer_feedback`。

### 8.5 检索/知识库管理接口（管理员 `@RequireRole({4})`，前缀 `/ai/kb`）

| 方法与路径 | 说明 |
|---|---|
| `GET /ai/kb/docs` | 文档列表（docCode、标题、来源、版本、块数） |
| `GET /ai/kb/chunks?pageNum&pageSize&keyword&docCode&vectorStatus&enabled` | 知识块分页（含 `vectorStatus: 0未入/1已入/2待同步`） |
| `POST /ai/kb/import` `{jsonl}` | 按 doc_code + chunk_no 幂等导入，内容变化才重新 embedding（每批 10 条） |
| `POST /ai/kb/reindex` | 清空向量表后全量重嵌启用块 |
| `PUT /ai/kb/chunk/{id}/toggle` | 启停单块并同步增删向量 |
| `DELETE /ai/kb/doc/{id}` | 删除文档，级联清 chunk 与向量 |
| `POST /ai/kb/search` `{query, mode, topK, minScore, patientAgeMonths, disease, topic}` | 检索调试/评测；`mode = dense|lexical|hybrid|hybrid_rewrite|full`（消融） |
| `GET /ai/kb/logs?pageNum&pageSize&hit` | RAG 检索日志（分数、候选、改写、耗时、拒答原因） |
| `GET /ai/kb/gaps?topN` | 知识盲区：高频拒答聚合、负反馈列表、命中率 |

`/ai/kb/search` 返回 `RagSearchResultVO`：`mode, query, hit, refuseReason, finalTopScore, denseTopScore, degraded, degradeReasons, rewrittenQueries, rewriteTriggered, rerankApplied, retrieveMs, rewriteMs, rerankMs, chunks[{chunkId, qaCode, chunkType, question, content, evidence, sourceTitle, score, denseScore, lexicalScore, rerankScore, origin, denseRank, lexicalRank, rewriteRank, rerankRank}]`。

### 8.6 降级与配置

- `ai.rag.enabled=false`、无 `DASHSCOPE_API_KEY`、`kb.vector.enabled=false` 或 PG 不可达 → 对话自动走旧 FAQ 链路；`/ai/kb/import` 仍可写 MySQL（`vectorStatus=0`），之后在有 PG 的机器 `POST /ai/kb/reindex` 补向量。
- `ai.rag.rewrite.enabled` / `ai.rag.rerank.enabled` 可单独关闭；rerank 失败返回空结果由服务端退化 RRF，并在日志/评测中标记。
- 关键参数：`min-score=0.45`（需用 `scripts/rag_eval.py` 校准并更新 yml）、`top-k=4`、`recall-k=10`、`recall-floor=0.20`、`rewrite.trigger-score=0.55`、`embed-batch-size=10`。
