# 视觉康复随访知识问答与依从性预警系统

面向连锁视光／视觉康复机构的随访管理平台：覆盖患者建档与归属、随访计划执行、每日训练打卡与依从性计算、依从性分级预警、基于 RAG 的训练知识问答，以及多院区数据隔离的经营看板。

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
- **依从性预警引擎**：依从性连续下滑、随访逾期、复查超期、训练未达标、集中结案（飞单嫌疑），1—3 级分级推送
- **RAG 训练知识问答**：视觉康复知识库检索增强问答，回答附引用来源；命中眼部急症或自伤风险表达时跳过生成、直接输出就医指引并转人工
- **区域数据隔离与经营看板**：GB/T 2260 行政区划码前缀匹配，省／市／区县三级隔离
- **科研数据导出与审计**：申请—审批—匿名化导出，关键操作日志可检索

## 技术栈

- 后端：SpringBoot 3.2.5、MyBatis-Plus、MySQL 8、JWT、WebSocket
- 前端：Vue 3 + Vite
- 文件存储：本地存储（可切换阿里云 OSS）
- AI：DashScope（OpenAI 兼容）对话模型，未配置时降级为本地知识库问答
- RAG 规划：Spring AI + Embedding + 向量库（pgvector / Milvus）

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
schema_upgrade_v1.1.sql ~ schema_upgrade_v1.6.sql
demo_vision_seed.sql      # 演示数据（视光场景）
demo_region_seed.sql      # 区域隔离演示数据
```

### 2. 后端

```bash
cd backend
cp src/main/resources/application.example.yml src/main/resources/application.yml
# 编辑 application.yml：数据库口令、jwt.secret；如需 AI 问答再填 ai.api-key
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8080
```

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

- `backend/docs/需求对齐_v1.4.md`、`需求对齐_v1.7.md`：需求对照与改造说明
- `backend/docs/毕设题目审核表_课题简介.md`：题目审核表用课题简介
- `backend/scripts/*.py`、`frontend/scripts/verify-v14.mjs`：区域隔离、AI 口径、打卡口径实测脚本
