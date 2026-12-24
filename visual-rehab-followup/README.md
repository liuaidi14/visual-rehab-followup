# 视觉康复随访知识问答与依从性预警系统

面向连锁视光／视觉康复机构的随访管理平台：覆盖患者建档与归属、随访计划执行、每日训练打卡与依从性计算、依从性分级预警、基于 RAG 的训练知识问答，以及多院区数据隔离的经营看板。

> **换机继续 / 待完成事项**：本机（无 Docker、无 MySQL、无百炼 Key）只完成了编译与空上下文启动验证；运行时验收、向量库入库、评测脚本、语料补库步骤见 **[HANDOFF.md](./HANDOFF.md)**；语料源文件与加工脚本见 **[corpus/](./corpus/)**。

## 主要角色

| 角色 | 职责 |
| --- | --- |
| 随访顾问 | 所辖患者建档、随访执行、预警处理、复查提醒（仅本人名下患者） |
| 医生／视光师 | 病历、训练方案、量表评估、结案判定 |
| 区域经理 | 本区域业务数据只读查看（无写权限） |
| 系统管理员 | 账号、院区、区域、量表、知识库、预警规则维护，审计日志查询 |
| 患者 | 移动端查看训练计划、每日打卡、填写量表、上传资料、AI 问答 |

## 核心功能

- **患者档案与归属管理**：建档、病种与视力／屈光度记录、责任顾问绑定、转介、结案／撤销结案，全程留痕（防飞单）
- **随访计划与执行**：微信 / 电话 / 现场 / 患者自助打卡四种随访类型，逾期自动进入待办
- **每日训练打卡与依从性**：训练完成度、遮盖戴镜执行、户外时长三项指标折算，近 7 天滑动均值回写档案
- **依从性预警引擎（可解释风险评分 + 规则可配置）**：六因子风险评分卡（近7日均值、14天趋势斜率、缺卡率、训练/遮盖未达标、随访逾期、量表负向）生成 1—3 级预警；规则阈值/权重/依据存 `alert_rules` 后台可维护；保留流失 30 天、集中建档、集中结案（飞单嫌疑）扫描
- **预警 → RAG 干预闭环**：预警自动检索知识库生成个性化干预建议（带引用片段），顾问处置时登记处置结果并写审计日志；处置后 7 天自动对比依从性变化，提供处置组/未处置组效果统计
- **RAG 训练知识问答**：Spring AI + pgvector 混合检索（向量 + 中文二元组关键词 → RRF → 自适应查询改写 → gte-rerank 重排 → 元数据先验 → 阈值拒答），回答带可溯源的 `[n]` 引用并落库，支持用户点赞/点踩与检索日志/知识盲区运营；命中眼部急症或自伤风险表达时仍在检索前跳过生成、直接输出就医指引并转人工
- **区域数据隔离与经营看板**：GB/T 2260 行政区划码前缀匹配，省／市／区县三级隔离
- **科研数据导出与审计**：申请—审批—匿名化导出，关键操作日志可检索

## 技术栈

- 后端：SpringBoot 3.4.5、MyBatis-Plus、MySQL 8、Redis、JWT、WebSocket
- 前端：Vue 3 + Vite
- 文件存储：本地存储（可切换阿里云 OSS）
- AI / RAG：**Spring AI 1.0.0**（`OpenAiChatModel` + `OpenAiEmbeddingModel`，DashScope OpenAI 兼容端点）+ **PostgreSQL 16 + pgvector**（Spring AI `PgVectorStore`，HNSW 余弦）；重排 `gte-rerank-v2`；未配置 Key 或未起向量库时自动降级为本地 FAQ 关键词链路
- 向量库运维：仓库根 `docker-compose.yml`（`docker compose up -d` 启动 `pgvector/pgvector:pg16`，库 `rehab_kb`，表 `kb_vector_store` 由 Spring AI 自动建表/装扩展）

### RAG 与预警闭环一句话

`附件4 语料 + 平台 FAQ → 82 chunk 入库/向量化 → 提问：风险护栏 → 双路召回 + RRF + 自适应改写 + 重排 + 月龄/病种先验 → 阈值拒答或闭卷生成（[n] 引用落库）→ 检索日志/反馈/知识盲区 → 补充语料重新索引`
`打卡/量表 → 风险评分与日快照 → 可配置规则预警 → RAG 干预建议（引用可溯源）→ 处置结果+操作日志 → 7 天依从性对比 → 效果统计`

## 目录结构

```
backend/            SpringBoot 后端
  src/main/java/    controller / service / mapper / entity / dto / ai ...
  src/main/resources/mapper  MyBatis XML
  docs/             数据库脚本（schema.sql、schema_upgrade_v1.x.sql、演示数据）与需求对齐文档
  scripts/          接口验收脚本（Python）
frontend/           Vue 3 前端（vite）
  src/               views / components / stores / lib
  scripts/          界面截图与流程验收脚本（Node + playwright-core）
```

## 本地启动

### 1. 数据库

按顺序执行 `backend/docs/` 下的脚本（MySQL 8）：

```
schema.sql
schema_upgrade_v1.1.sql ~ schema_upgrade_v1.8.sql
demo_vision_seed.sql      # 演示数据（视光场景）
demo_region_seed.sql      # 区域隔离演示数据
```

`v1.8` 新增：RAG 知识库源表（`kb_documents / kb_chunks`）、引用明细 `ai_message_references`、检索日志 `rag_query_logs`、反馈 `ai_answer_feedback`、风险快照 `patient_risk_snapshots`、规则表 `alert_rules`、干预建议 `alert_interventions`，以及 `alert_records / followup_records` 的扩展列与 5 条规则种子。

### 1.5 向量库（Docker，可选但 RAG 必需）

```bash
docker compose up -d          # 启动 pgvector/pgvector:pg16（库 rehab_kb / 用户 kb，默认口令 kb_local_pwd）
```

### 2. 后端

```bash
cd backend
cp src/main/resources/application.example.yml src/main/resources/application.yml
# 编辑 application.yml：数据库口令、jwt.secret；RAG 需填入 DASHSCOPE_API_KEY（或 export DASHSCOPE_API_KEY=...）
# 启用向量库：export KB_VECTOR_ENABLED=true（或在 yml 里改 kb.vector.enabled: true）
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8080
```

首次启动且 `kb_chunks` 为空时，`CorpusBootstrap` 会自动导入 `classpath:corpus/kb_seed.jsonl`（82 个 chunk）并调用
`text-embedding-v3` 写入 pgvector；若本机没起 PG，保持 `KB_VECTOR_ENABLED=false` 也能启动（RAG 自动降级到旧 FAQ 链路），
之后在 Docker 机器上启用向量库并调用管理端「RAG 知识库 → 重建向量索引」即可补齐向量。

### 3. 前端

```bash
cd frontend
npm install
npx vite --port 5173
```

访问 `http://127.0.0.1:5173`。接口文档（Knife4j）：`http://127.0.0.1:8080/doc.html`。

## 安全说明

- `application.yml` 已被 `.gitignore` 忽略，仓库只保留 `application.example.yml` 模板；数据库口令、OSS 凭证、模型 API Key、JWT 密钥请只填在本地
- 验收脚本中的口令与 JWT 密钥改为从环境变量读取（`MYSQL_PWD`、`JWT_SECRET`）
- 演示数据仅用于本地开发，请勿用于生产环境

## 文档

- `backend/docs/需求对齐_v1.8.md`：**本版核心设计文档**（选型、检索策略、评分卡因子与依据、接口契约、评测口径、局限）
- `backend/docs/需求对齐_v1.4.md`、`需求对齐_v1.7.md`：历史需求对照
- `backend/docs/毕设题目审核表_课题简介.md`：题目审核表用课题简介
- `backend/scripts/rag_eval.py`、`rag_judge_eval.py`、`alert_rule_check.py`：检索消融、LLM-as-judge 生成评测、风险预警闭环验收（输出与运行说明见 `backend/docs/eval/README.md`）
- `backend/scripts/ai_scope_check.py`、`checkin_scope_check.py`、`region_scope_check.py`、`frontend/scripts/*.mjs`：旧口径回归与界面验收
