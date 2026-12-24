# HANDOFF · 换机继续做（未完成事项 + 逐步指令）

> 更新时间：2026-12-24 ｜ 代码版本：v1.8（Spring AI 1.0.0 + pgvector 的 RAG + 可解释依从性预警闭环）
> 相关文档：[README.md](./README.md) ｜ [corpus/README.md](./corpus/README.md) ｜ [backend/docs/需求对齐_v1.8.md](./backend/docs/需求对齐_v1.8.md) ｜ [backend/docs/eval/README.md](./backend/docs/eval/README.md) ｜ [backend/docs/数据库设计文档.md](./backend/docs/数据库设计文档.md)

---

## 0. 一分钟读懂现状

| 项目 | 状态 | 说明 |
|---|---|---|
| 后端代码（Boot 3.4.5 + Spring AI 1.0.0） | ✅ 编译通过 | 旧机临时下载 JDK 17 + Maven 3.9.16 完成 `mvn -DskipTests compile` |
| Spring 上下文装配 | ✅ 冒烟通过 | 假库配置下 `Started BackendApplication`（未连真实 MySQL） |
| 前端构建 | ✅ `npm run build` 通过 | Vite 生产构建 |
| 语料与评测集 | ✅ 已生成并入仓 | 82 chunk（`kb_seed.jsonl`）+ 76 条评测（`rag_eval_set.csv`）；源文件与脚本在 `corpus/` |
| **MySQL 建表 / 定量数据** | ❌ **未执行** | 旧机没有 MySQL 8 服务 |
| **pgvector 起库 / embedding 入库** | ❌ **未执行** | 旧机没有 Docker；`PgVectorStore` 自动建表与相似度检索是**最大未验证点** |
| **真实 LLM / embedding 调用** | ❌ **未执行** | 旧机没有 `DASHSCOPE_API_KEY`；Spring AI `OpenAiChatModel` 只过了编译 |
| **运行时验收脚本** | ❌ **未执行** | `rag_eval.py`、`rag_judge_eval.py`、`alert_rule_check.py`、旧口径回归、前端 E2E 都没跑 |
| 2026《弱视诊疗指南》入库 | ❌ 阻塞 | nhc.gov.cn 反爬（HTTP 412），拿不到原文 |
| 阈值/权重专家校准、康复师盲评 | ❌ 待做 | 需要真人访谈/打分（见第 6 节） |

**一句话**：代码写完了、能编译能构建；**所有"跑起来才有数据"的步骤都留到这轮换机做**，全部步骤在第 4、5 节。

**换机怎么把这堆东西带过去（两种都行）**：
- **U 盘（推荐，省事）**：直接拷贝整个 `visual-rehab-followup` 文件夹（约 1.1 GB）。里面有 `_offline/` 离线环境包（JDK 17 + Maven + 全部 Maven 依赖缓存 + Node + Python，详见第 2.5 节），还自带 `frontend/node_modules` 与 `backend/target`，新机**不用装 JDK/Node，也不用联网下依赖**。
- **GitHub**：见第 3 节；仓库里**没有** `_offline/`、`target/`、`node_modules/`、`dist/`、`application.yml`（都被 `.gitignore` 忽略），新机需自备环境或另外拷 `_offline/`。

---

## 1. 旧机做不了的原因（如实记录）

1. **没有 Docker / PostgreSQL**：本机只有 Git Bash + Node + Python，无 Docker Desktop、无 pgvector，`docker compose up -d` 无法执行。
2. **没有 MySQL 服务**：Maven 编译需要的数据源只是占位/假配置，`schema.sql ~ v1.8.sql` 一次都没实际执行。
3. **没有阿里云百炼 API Key**：`text-embedding-v3`、`gte-rerank-v2`、`qwen-plus` 都没真正调用过，RAG 链路只做了代码级检查。
4. **nhc.gov.cn 反爬**：`https://www.nhc.gov.cn/...` 直接返回 HTTP 412（JS 校验），curl/脚本取不到 2026 年三份指南的 PDF。

旧机只产出了一个临时工具目录（**不属于仓库**）：`D:\WorkBuddy\workspace\2026-12-23-13-24-32\bootstrap-tools\`（JDK 17 + Maven 3.9.16 + settings.xml）。新机请自己装环境，不要指望这个目录。

---

## 2. 新机环境清单

| 组件 | 版本要求 | 用途 | 备注 |
|---|---|---|---|
| JDK | **17**（Temurin/OpenJDK 17 均可） | 编译启动后端 | 不要用 JDK 21 以外的乱版本，Boot 3.4.5 + Spring AI 1.0.0 按 17 验证 |
| Maven | 3.9.x | 构建后端 | IDEA 内置 Maven 也行；国内下载慢见第 7 节镜像 |
| Node.js | 18.18+ 或 20 LTS | 前端 Vite | 自带的 npm 即可 |
| MySQL | **8.0**（不是 5.7） | 业务主库 `rehab_followup_system` | utf8mb4；脚本里有 8.0 语法/排序规则 |
| Docker Desktop | 含 `docker compose` v2 | 跑 `pgvector/pgvector:pg16` | Win 家庭版需先 `wsl --install` |
| Python | 3.8+ | 语料构建 + 验收脚本 | Windows 下命令带 `-X utf8` 防中文路径 GBK 报错 |
| Git | 任意新版 | 拉代码 | — |
| 浏览器 | Chrome / Edge | 前端联调 + 后台操作 | — |

Windows 可用 winget 快速装：`winget install EclipseAdoptium.Temurin.17.JDK`、`winget install Apache.Maven`、`winget install OpenJS.NodeJS.LTS`、`winget install Docker.DockerDesktop`（MySQL 建议装 MySQL Installer 8.0，装完确认命令行 `mysql` 在 PATH 里）。

> 若走 **U 盘整目录拷贝**（带 `_offline/`），JDK / Maven / Node / Python **都不用装**，见第 2.5 节；只需准备 Docker（pgvector 镜像）与 MySQL 8。

**还需要准备的外部凭据**（不要写进仓库）：
- 阿里云百炼 `DASHSCOPE_API_KEY`：账号需**开通** `text-embedding-v3`、`gte-rerank-v2`、`qwen-plus` 三个模型（在百炼控制台模型广场确认）。
- 本机 MySQL root 口令（或自建账号）。
- pgvector 本地开发口令默认 `kb_local_pwd`（见 `docker-compose.yml`，仅本地用）。

---

## 2.5 离线环境包 `_offline/`（U 盘整目录拷贝用，已被 `.gitignore` 忽略，**不会进 GitHub**）

旧机已经就绪、GitHub 上没有的运行环境，全部放在项目根 `_offline/`（约 870 MB），到新机**不需安装**，只在本项目窗口里生效，不改注册表/系统环境变量：

| 路径 | 内容 | 大小 |
|---|---|---|
| `_offline/jdk-17.0.21.1+2/` | Temurin JDK 17.0.21（Windows x64） | ~305 MB |
| `_offline/apache-maven-3.9.16/` | Maven 3.9.16 | ~11 MB |
| `_offline/maven-repo/` | 旧机 `~/.m2/repository` 全量副本（Boot 3.4.5 + Spring AI 1.0.0 + 构建插件；已清 `_remote.repositories`；**2026-12-24 实测 `-o package` 退出码 0**） | ~117 MB |
| `_offline/node/` | Node.js（Windows x64，带 npm） | ~108 MB |
| `_offline/python/` | Python 3.12（Windows x64，跑脚本用） | ~320 MB |
| `_offline/env.cmd` | 把上述工具加入**当前 cmd 窗口** PATH（`call _offline\env.cmd`） | — |
| `_offline/check-env.cmd` | 打印 java / mvn / node / python 版本自检 | — |
| `_offline/build-backend.cmd` | 用内置 JDK+Maven+离线仓库打包后端（先 `-o` 离线，缺包自动回退阿里云镜像联网） | — |
| `_offline/run-backend.cmd` | 用内置 JDK 启动 jar（会先检查 `application.yml` 是否存在） | — |
| `_offline/dev-frontend.cmd` | 用内置 Node 启动 Vite（`node_modules` 缺失时才 `npm install`） | — |
| `_offline/settings-aliyun.xml` | 联网构建时的阿里云 Maven 镜像配置 | — |
| `_offline/README.md` | 离线包说明与新机用法 | — |

**新机用 U 盘拿到整个文件夹后，在第 4 节里可以这样代替"装环境"**：
```bat
cd /d <新机路径>\visual-rehab-followup
_offline\check-env.cmd            :: 确认四个工具版本
_offline\build-backend.cmd        :: 代替 mvn -DskipTests package
_offline\run-backend.cmd          :: 代替 java -jar target\...
_offline\dev-frontend.cmd         :: 代替 cd frontend && npm run dev（另开窗口）
_offline\python\python.exe -X utf8 backend\scripts\rag_eval.py   :: 跑脚本用内置 Python
```
- 整目录拷贝时，`frontend\node_modules`（53 MB）、`frontend\dist`、`backend\target` 本来就在项目里，一起被拷走；**不要只从 GitHub clone 后指望有这些**。
- 离线包**不含**：MySQL 8、Docker/pgvector 镜像、`DASHSCOPE_API_KEY`、`application.yml`（原因：旧机本来就没有 / 属敏感配置），仍需按第 2、4 节准备。
- 如果新机用不惯便携版（或不是 Windows x64），删 `_offline/` 按第 2 节正常装环境即可，不影响代码。

---

## 3. 先处理 GitHub 上传（重要，git 目录是嵌套的）

> **进度（2026-12-24 15:13 更新）**：**已推送成功**。远端 `main` = `f43602e`（GitHub：`https://github.com/liuaidi14/visual-rehab-followup`），本地与远端一致（`## main...origin/main`）。
> 提交记录：`f12bbb1`（v1.8 代码 + HANDOFF + corpus + 离线包说明，360 files changed，含 283 个旧根路径 → 子目录 rename）→ `f43602e`（HANDOFF 补充）→ 后续 docs 提交。
> 当时认证踩坑记录：浏览器登录的是 `andy-liu0199`，对 `liuaidi14/visual-rehab-followup` 无权限（403 Permission denied）；先在 `liuaidi14` 账号把 `andy-liu0199` 加为 Collaborator 并接受邀请后推送成功。
> **⚠️ 父目录现在多了无关文件** `CordysCRM/` 和 `cordys-crm-offline-installer-v1.10.1-lts-aarch64.tar.gz`，**不要再执行 `git add -A`**（会把它们一起提交进这个仓库）。以后只加项目：`git add -u && git add visual-rehab-followup`。
> 新机 clone 后进入的是 `visual-rehab-followup/` 目录；GitHub 版本**不含** `_offline/`、`backend/target/`、`frontend/node_modules/`、`frontend/dist/`、`application.yml`（都被 `.gitignore` 忽略），这些只随 U 盘整目录拷贝。

**仓库结构现状（已生效）**
- 远程 `https://github.com/liuaidi14/visual-rehab-followup.git` 的 `main` 历史：`31e8f6d`（最初把项目放在仓库根）→ `f12bbb1`（v1.8 全部代码/语料/文档，项目整体移入子目录 `visual-rehab-followup/`）→ `f43602e`（HANDOFF 补充）→ 最新 docs 提交。
- Git 的根目录在**上一级** `D:\workspace\2026-12-24`（有 `.git` 的那层），代码在 `visual-rehab-followup\` 子目录里；仓库顶层现在只有一个 `visual-rehab-followup/` 目录，新机 clone 后 `cd visual-rehab-followup` 再执行第 4 节命令。
- 以后在本机继续改代码后提交（**不要用 `git add -A`**，父目录有无关的 `CordysCRM/` 和 tar.gz）：
  ```bash
  cd /d/workspace/2026-12-24
  git add -u
  git add visual-rehab-followup
  git -c user.name="Olick" -c user.email="liuaidi14@users.noreply.github.com" commit -m "描述你的改动"
  git push origin main
  ```
  （本机 git 没配 user.name/email，所以提交时显式带上 `-c`；配一次 `git config user.name/user.email` 后可省略。推送若弹浏览器登录，要用有权限的 `andy-liu0199`——已被加为 Collaborator。）
- 当初考虑过的「方案 A：父目录 `git add -A` 整体提交」「方案 B：删 `.git` 重新 init 强推」均**未采用**（方案 A 会把 CordysCRM 等无关文件带进来，方案 B 会重写历史），保留这一段仅作决策回溯。

**上传前务必确认**：
```bash
cd /d/workspace/2026-12-24
git status --short | grep -E "target/|node_modules/|dist/|application\.yml|_offline/"   # 应该无输出
```
`backend/src/main/resources/application.yml` 含真实数据库口令与 API Key，**已在 `.gitignore` 中，永远不要 `git add -f`**；`_offline/`（870 MB 便携环境）也已加入 `.gitignore`，只走 U 盘，不上 GitHub。

---

## 4. 新机跑起来（按顺序，命令可直接复制）

以下命令都在**项目根** `visual-rehab-followup/` 下执行（若用方案 A，clone 后先 `cd visual-rehab-followup`）。

### 4.1 启动向量库（pgvector）

```bash
docker compose up -d
docker compose ps                       # 等 STATUS 变成 healthy（约 10~20 秒）
docker exec rehab-kb-pg psql -U kb -d rehab_kb -c "select version();"
```

- 默认映射宿主机 `5432`；若本机已有 PostgreSQL 占用，改用 `KB_PG_PORT=55432 docker compose up -d`，并把 4.3 的 `kb.vector.jdbc-url` 端口一起改成 `55432`。
- 数据在命名卷 `kb_pgdata`，`docker compose down` 不丢；要清空用 `docker compose down -v`。
- 验证扩展：`docker exec rehab-kb-pg psql -U kb -d rehab_kb -c "\dx"` → 首次启动应能看到 `vector / hstore / uuid-ossp`（由 Spring AI 建表时自动安装；没看到就等后端启动后再查）。

### 4.2 建 MySQL 库并按顺序执行 SQL

库名 `rehab_followup_system`，字符集 `utf8mb4`。**顺序不能乱**（v1.8 依赖前面版本建的表和 FAQ 种子）。

```bash
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS rehab_followup_system DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"

cd backend/docs
for f in schema.sql schema_upgrade_v1.1.sql schema_upgrade_v1.2.sql schema_upgrade_v1.3.sql schema_upgrade_v1.4.sql schema_upgrade_v1.5.sql schema_upgrade_v1.6.sql schema_upgrade_v1.8.sql demo_vision_seed.sql demo_region_seed.sql; do
  echo ">>> $f"
  mysql -uroot -p --default-character-set=utf8mb4 rehab_followup_system < "$f" || { echo "FAILED: $f"; break; }
done
cd ../..
```

- 不想用命令行：用 Navicat / Workbench 建库后，按上面同一顺序逐个"运行 SQL 文件"（字符集选 utf8mb4）。
- 注意：**没有 `schema_upgrade_v1.7.sql`**，1.6 之后直接跑 1.8（这是正常的，v1.8 已合并需要的内容）。
- 执行完自检：
  ```sql
  SELECT COUNT(*) FROM alert_rules;                           -- 期望 5（LOST_30D / CONCENTRATED_GAP / CONCENTRATED_CLOSE / CHECKIN_POOR_DAY / ADHERENCE_RISK）
  SHOW COLUMNS FROM alert_records LIKE 'handle_result';       -- 期望存在
  SHOW COLUMNS FROM followup_records LIKE '%_score';          -- 期望有 training_score / wear_score / outdoor_score
  SHOW TABLES LIKE 'kb_%';                                    -- 期望 kb_documents / kb_chunks
  ```
- `schema_upgrade_v1.8.sql` 设计为可重复执行（幂等存储过程），跑两遍不报错属正常。

### 4.3 配置后端 `application.yml`

```bash
cd backend/src/main/resources
cp application.example.yml application.yml
# 用编辑器打开 application.yml，按下表填
```

| 配置项（`application.yml`） | 填什么 | 说明 |
|---|---|---|
| `spring.datasource.url` | `jdbc:mysql://127.0.0.1:3306/rehab_followup_system?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai` | 库名别写错 |
| `spring.datasource.username` / `password` | 你的 MySQL 账号口令 | 不要提交 |
| `jwt.secret` | 随机长字符串（≥32 字节） | 示例值只用于本地 |
| `ai.enabled` | `true` | 总开关 |
| `ai.api-key` | 你的 `DASHSCOPE_API_KEY`（或写成 `${DASHSCOPE_API_KEY:your_dashscope_api_key}` 然后 `export`） | **保留占位值 `your_dashscope_api_key` 等于没配**，会自动降级本地 FAQ |
| `ai.engine` | `spring-ai`（默认） | `bailian` 是旧的备用 HTTP 客户端，只在对照/排障时用 |
| `ai.model` | `qwen-plus` | 对话模型 |
| `ai.base-url` | `https://dashscope.aliyuncs.com/compatible-mode/v1` | 兼容端点，别改成 dashscope 原生 `/api/v1` |
| `ai.rag.enabled` | `true` | RAG 总开关 |
| `ai.rag.embedding-model` / `embedding-dimensions` | `text-embedding-v3` / `1024` | 与 pgvector 维度必须一致，**别改 1024** |
| `ai.rag.embed-batch-size` | `10` | DashScope 批量上限 |
| `ai.rag.min-score` | 先 `0.45` | 等 `rag_eval.py` 报告出来再校准回写 |
| `ai.rag.top-k` / `recall-k` / `recall-floor` | `4` / `10` / `0.20` | prompt 片段数 / 单路召回数 / 向量库粗筛下限 |
| `ai.rag.temperature` | `0.3` | RAG 生成温度（低=少发挥） |
| `ai.rag.rewrite.enabled` / `trigger-score` / `max-queries` | `true` / `0.55` / `2` | 低置信才触发的查询改写 |
| `ai.rag.rerank.enabled` / `model` | `true` / `gte-rerank-v2` | 没开通就设 `false`（自动退化 RRF，不算故障） |
| **`kb.vector.enabled`** | **`true`** | **最容易忘的一项**：默认是 `false`，不改成 `true` 永远走旧 FAQ 链路 |
| `kb.vector.jdbc-url` | `jdbc:postgresql://127.0.0.1:5432/rehab_kb` | 改了 Docker 端口这里同步改 |
| `kb.vector.username` / `password` | `kb` / `kb_local_pwd` | 与 `docker-compose.yml` 一致（改了 compose 同步改） |
| `kb.vector.table-name` / `dimensions` / `initialize-schema` | `kb_vector_store` / `1024` / `true` | 首次启动自动建表装扩展 |

> 所有键都能用环境变量覆盖（Spring 宽松绑定）：`DASHSCOPE_API_KEY=... KB_VECTOR_ENABLED=true java -jar ...`。
> 若 `application.example.yml` 里的键名与本表有出入，**以仓库里的 `application.example.yml` 注释和 `AiProperties.java` / `KbVectorProperties.java` 为准**。

### 4.4 编译、启动后端与前端

```bash
# 后端（JDK17；第一次会拉 Spring AI 依赖，约 2~5 分钟）
# Windows 且已带 _offline 离线包：可直接跑 _offline\build-backend.cmd → _offline\run-backend.cmd，免装 JDK/Maven
cd backend
mvn -DskipTests package
java -jar target/backend-0.0.1-SNAPSHOT.jar            # 看到 Started BackendApplication 即成功

# 另开一个终端：前端（Windows 离线包：_offline\dev-frontend.cmd）
cd frontend
npm install
npm run dev                                            # 按终端提示打开 http://localhost:5173
```

- 用 IDEA：`BackendApplication` 直接 Run 即可（注意 Project SDK 选 JDK 17）。
- 首次启动观察日志：`CorpusBootstrap` 检测到 `kb_chunks` 为空 → 自动导入 `corpus/kb_seed.jsonl` 的 82 个 chunk → 调 embedding（10 条/批，约 9 批，耗时约 1 分钟，视网络）。日志里应出现 `kb_chunks` 导入与向量同步相关输出。
- 旧机编译时把 Maven 中央仓库换成了阿里云镜像（本机直连慢）。如新机拉依赖超时，在 `%USERPROFILE%\.m2\settings.xml` 写入：
  ```xml
  <settings xmlns="http://maven.apache.org/SETTINGS/1.0.0">
    <mirrors><mirror><id>aliyunmaven</id><mirrorOf>central</mirrorOf>
      <url>https://maven.aliyun.com/repository/public</url></mirror></mirrors>
  </settings>
  ```

### 4.5 启动后冒烟检查（逐条确认，5 分钟）

1. **运行模式**：浏览器或 curl 调 `GET http://localhost:8080/ai/status`（需登录态可先看后台页）→ 期望 `enabled=true, mode="bailian", ragEnabled=true, vectorEnabled=true, kbChunks=82`。
   - 若 `vectorEnabled=false` → 4.3 的 `kb.vector.enabled` 没生效或 PG 连不上（看启动日志）。
2. **向量表数量**：
   ```bash
   docker exec rehab-kb-pg psql -U kb -d rehab_kb -c "select count(*) from kb_vector_store;"
   ```
   期望 **82**；不是 82 就去后台「系统管理 → RAG 知识库 → 重建向量索引」，或看 `kb_chunks` 里 `vector_status` 分布（`1`=已入向量，`0`=未入，`2`=待同步）。
3. **后台**：登录（演示管理员见 `backend/docs/eval/README.md`，默认 `admin` / `446662`，以你的种子数据为准）→ 系统管理：
   - 「RAG 知识库」：3 个文档（`ATT4_QA_2021` 49 块、`ATT4_TEXT_2021` 11 块、`FAQ_PLATFORM_2025` 22 块），向量状态正常；
   - 「检索运维」：有命中率/盲区/日志页；
   - 「预警规则」：5 条规则可编辑、能保存。
4. **问答冒烟**（AI 助手页）：
   - 问「**宝宝眼屎是大量脓性的要紧吗？**」→ 应命中附件4 问答 N11 类（眼部分泌物脓性 → 警惕化脓性结膜炎/转诊），回答带 `[1]` 与可展开的「依据来源」卡；
   - 问「**遮盖训练每天要戴多久？**」→ 应从平台 FAQ-01 命中回答（这是 R01 由"应拒答"被 FAQ 覆盖的用例）；
   - 问「**散瞳验光对孩子眼睛有伤害吗？**」→ **应拒答**（"知识库未收录/建议咨询医生或转人工"），`rag_query_logs` 里 `hit=0`；这是预期行为，不是 bug；
   - 点「有帮助 / 没帮助」→ 刷新页面引用与反馈仍在（引用已落 `ai_message_references`）。
5. **预警闭环冒烟**：用患者端提交一条打卡「训练基本没做 / 遮盖大部分没做到」→ 顾问/管理员预警中心应出现 `CHECKIN_POOR_DAY`（`rule_code`）预警，展开有「评分依据（因子拆解）」与「个性化干预建议」（来源 `RAG 检索` 或 `规则模板`）；在「预警规则」里改某条参数保存后，重新触发能看到阈值生效。
6. **降级路径**（可选，验证不会挂）：把 `kb.vector.enabled=false` 重启 → 系统仍可启动、问答走旧 FAQ 链路（`source` 为 `bailian/local/rule`），说明答辩演示没有 Docker 时也能临时兜底。

---

## 5. 运行时验收与评测脚本（旧机一次都没跑过）

前提：第 4 节已跑起来（后端 8080、前端 5173、MySQL、pgvector 正常）。**脚本顶部有后端地址 / 数据库连接 / 管理员账号常量**，若与本机不同，先按脚本顶部注释改成你的；默认值见 `backend/docs/eval/README.md`。

| 顺序 | 命令（项目根执行） | 作用 | 产物/预期 |
|---|---|---|---|
| 1 | `python -X utf8 backend/scripts/ai_scope_check.py` | 旧 AI 口径回归（话题/风险等 10 条断言） | 全部 PASS；**若此处失败先别往下走** |
| 2 | `python -X utf8 backend/scripts/checkin_scope_check.py` | 打卡与依从性口径回归 | 全 PASS（注意：异常打卡只生成 `CHECKIN_POOR_DAY`，不再同请求重复触发 `ADHERENCE_RISK`） |
| 3 | `python -X utf8 backend/scripts/region_scope_check.py` | 区域隔离回归 | 全 PASS |
| 4 | `python -X utf8 backend/scripts/rag_eval.py` | 检索消融：`lexical/dense/hybrid/hybrid_rewrite/full` 五档 Recall@1/3、MRR、nDCG@3、误拒率、拒答准确率 + `min-score 0.35~0.60` 阈值扫描 | 生成 `backend/docs/eval/rag_eval_report.md`；按报告把最佳阈值写回 `ai.rag.min-score` 并重启，再跑一遍定稿 |
| 5 | `python -X utf8 backend/scripts/rag_judge_eval.py` | 生成质量 LLM-as-judge（准确性/完整性/引用一致性/安全性）+ 拒答准确率 | `backend/docs/eval/rag_judge_report.md` + 20 条人工盲评 CSV（给康复师打分用） |
| 6 | `python -X utf8 backend/scripts/alert_rule_check.py` | 风险评分卡与预警闭环端到端（14 天合成序列 → 分数/因子/快照/去重/处置结果/操作日志/效果统计） | PASS；脚本会创建并清理自己的测试数据，**别对正式数据执行** |
| 7 | `node frontend/scripts/verify-v14.mjs`、`node frontend/scripts/flow-check.mjs`、`node frontend/scripts/check-alert.mjs` | 前端 E2E（区域/问答/预警页面交互） | 按脚本输出 PASS；若报缺模块：`cd frontend && npm i -D playwright && npx playwright install chromium`；具体断言看各脚本头部注释 |

- 跑完把 `rag_eval_report.md`、`rag_judge_report.md`、盲评 CSV 一起提交进仓库（`docs/eval/`），这些就是论文第 4 章的实验数据。
- 若第 4 步里 `full` 模式明显比 `hybrid_rewrite` 差（重排模型不可用/退化），看响应里的 `degraded/degradeReasons` 与日志的 `rerank_ms`；`gte-rerank-v2` 未开通就先设 `ai.rag.rerank.enabled=false` 重跑，报告里如实写"重排未启用"。
- Python 脚本只依赖标准库与本机 `mysql` 客户端（`alert_rule_check.py` 会直连 MySQL 校验）；若报 `ModuleNotFoundError` 按提示 `pip install` 对应包。

---

## 6. 之后要做的事（按优先级）

### P0 · 必须先跑通（这轮换机的核心）
- [ ] 执行第 4 节全部步骤，`kb_vector_store` 达到 82 条、5 个冒烟问题符合预期。
- [ ] 跑第 5 节 7 个脚本，保存全部报告；回归脚本必须全 PASS。
- [ ] 用 `rag_eval_report.md` 校准 `ai.rag.min-score`、把 `ai.rag.rerank.enabled` 的真实状态记录进论文。
- [ ] 修掉运行时暴露的 bug（预期高发点：PgVectorStore 过滤表达式/元数据字段名、embedding 批量报错、`citations` 与 `[n]` 对不上、SSE 中断）。

### P1 · 内容与论文数据
- [ ] **补 2026《弱视诊疗指南》**（见 `corpus/README.md` 第五节）：换机后先试 nhc 官网通知页/公众号转载/校园网 CNKI；切成 JSONL 后从后台「RAG 知识库 → 导入 JSONL」或「重建向量索引」。补库后重跑 `rag_eval.py`：4 条应拒答用例应部分转为"命中"，论文"语料覆盖"一节可写前后对比。
- [ ] **阈值与权重的专家校准**：带 20 条盲评表 + 干预建议样例，找 2~3 位视光/康复师打分（准确性/完整性/可读性/安全性 1–5 分 + 是否应转人工）；请 3~5 位康复师对六因子权重/30-50-70 切点提意见，结果回填 `alert_rules.params_json` 与 `basis_text`，论文口径从"工程设定"改为"专家校准后"。
- [ ] **患者端 `/assistant` 路由**（当前沿用员工端守卫，未放开）：若答辩要演示患者本人用 AI 问答，在路由守卫放行患者角色并在 `PatientLayout` 加入口；不做就在论文"局限"里保留说明。
- [ ] **真实 / 模拟数据口径**：若用真实患者数据，补伦理/知情同意/脱敏说明；无真实数据就明确写"模拟患者 + 专家校准阈值"，不要含糊。

### P2 · 答辩材料
- [ ] 开题报告 / 任务书 / 文献综述（30~50 篇，近 5 年为主）/ 外文翻译 2~3 篇 / 中期检查表。
- [ ] 论文第 4 章用 `docs/eval/` 的真实数字（检索消融表、阈值扫描、盲评均值、干预效果统计），不要手填编造数字。
- [ ] 答辩 PPT：建议按"题目拆解 → 为什么是闭环 → 检索策略消融图 → 预警评分卡因子 → 现场演示"讲；现场演示依赖本机 Docker + MySQL 都起着，**准备无 Docker 降级方案录屏**。
- [ ] 查重 / AIGC 检测前，对照 `backend/docs/需求对齐_v1.8.md` 核对全文口径一致（尤其"82 个 chunk / 76 条评测 / 权重为工程设定待校准"这几个数字与表述）。

---

## 7. 坑位速查（遇到先看这里）

| 症状 | 原因 | 处理 |
|---|---|---|
| 前端能开但回答总是"本地知识库/旧 FAQ"，没有引用卡 | `kb.vector.enabled` 还是 `false`；或 `ai.api-key` 还是占位值 `your_dashscope_api_key` | 改 `application.yml` 后重启；看 `/ai/status` 的 `ragEnabled/vectorEnabled/kbChunks` |
| 启动报端口 5432 被占用 / PG 连不上 | 本机已有 PostgreSQL 或 Docker 未启动 | `docker compose ps`；或改 `KB_PG_PORT=55432` 并同步 `kb.vector.jdbc-url` |
| `docker compose up -d` 启动后容器反复重启 | Docker Desktop 未启动 / WSL2 未启用 / 卷权限 | 先手动打开 Docker Desktop；家庭版 `wsl --install` 重启；`docker compose logs kb-pg` 看原因 |
| 首次启动 embedding 报错 | Key 无效、`text-embedding-v3` 未开通、单批超 10 条、某块内容为空 | 核对百炼控制台模型权限；`embed-batch-size: 10`；空 content 的 chunk 从 JSONL 删掉；先设 `kb.vector.enabled=false` 启动，修好后再开并点重建索引 |
| `kb_vector_store` 没有自动建表 / 扩展安装失败 | 连的是非超级用户或远程托管 PG 未装 pgvector | 用 `docker-compose.yml` 的本地库（`kb` 是超级用户）；云 PG 需先 `CREATE EXTENSION vector;` |
| 重排报错/结果乱 | `gte-rerank-v2` 未开通或模型名变更 | 看响应 `degraded/degradeReasons`；先 `ai.rag.rerank.enabled=false` 保底，`rag_eval` 报告标注"未启用重排" |
| `rag_eval.py` 大量拒答（误拒率高） | `min-score` 0.45 只是起点 | 按阈值扫描结果把最稳的值写回 `min-score`；仍高就看是不是 embedding 没入库（`kbChunks` 不对）或 query 改写/rerank 拖低分 |
| 导入 SQL 中文乱码 | 客户端没指定 utf8mb4 / Windows 控制台 GBK | 命令加 `--default-character-set=utf8mb4`；PowerShell 先 `chcp 65001`；Python 命令用 `python -X utf8` |
| MySQL 执行 SQL 报语法/排序规则错 | 装的是 MySQL 5.7 | 换 MySQL 8.0（脚本用了 8.0 特性） |
| Maven 依赖下载超时 | 直连中央仓库慢 | 配置阿里云镜像（见 4.4 的 settings.xml）；或直接用 `_offline\build-backend.cmd`（自带离线依赖仓库） |
| `_offline\build-backend.cmd` 离线阶段报缺包 | 之后改过 `pom.xml` 加了新依赖 | 脚本会自动回退阿里云在线模式再构建；如果彻底没网，先在能联网的机器跑一次 `mvn -Dmaven.repo.local=_offline\maven-repo dependency:go-offline` 补全缓存 |
| `_offline` 里的工具报"不是有效的 Win32 应用"或乱码 | 新机不是 Windows x64，或路径带 `!` | 改用第 2 节正常安装；不要用 `_offline` 便携包 |
| 启动报类找不到 / 版本冲突 | 用了非 JDK17 或改动 pom 版本 | 确认 `java -version` 是 17；Boot 3.4.5 + Spring AI 1.0.0 别乱升（Spring AI 1.1.x 要 Boot 3.5） |
| 前端 `npm run build` 失败 | Node 版本过低 | 用 Node 18.18+ / 20 LTS 重装 |
| 后端启动报 `Unknown database` | 没建库或库名不一致 | 执行 4.2 建库并核对 `spring.datasource.url` |
| `alert_rule_check.py` 失败 | 连接串/账号与脚本顶部不一致；或先跑了半截留脏数据 | 改脚本顶部为本机配置；按脚本打印定位；报告里的测试数据清理逻辑见脚本尾部 |
| git 上传后仓库里多了一层 `visual-rehab-followup/` | 见第 3 节方案 A | clone 后 `cd visual-rehab-followup` 再操作；或走方案 B |

**如果某一步在这台机器还是搞不定**（比如公司网络封 Docker Hub、装不了 MySQL）：
1. Docker Hub 拉不动镜像：给 Docker Desktop 配国内镜像加速器，或直接装本地 PostgreSQL 16 + 编译 pgvector 扩展，把 `kb.vector.jdbc-url` 指过去（代码不区分）。
2. MySQL 装不上：装个便携版/用 Laragon/XAMPP 的 MySQL 8，或临时用 Docker 的 `mysql:8` 容器（端口映射 3306）。
3. 实在没有百炼 Key：先用 `kb.vector.enabled=false` 把 MySQL、预警闭环、旧回归脚本跑通（除 RAG 评测外都能验）；RAG 的 `rag_eval.py`/`rag_judge_eval.py` 等拿到 Key 再补——**但论文第 4 章不能没有这两个报告**。
4. 任何一步卡住，把失败日志写到本文件第 10 节"换机执行记录"里再往下，不要在没跑通的情况下改代码口径。

---

## 8. 交付物地图（东西都在哪）

| 内容 | 位置 |
|---|---|
| 交接说明（本文件） | `HANDOFF.md` |
| 离线环境包（JDK/Maven/依赖缓存/Node/Python，仅 U 盘传，不进 git） | `_offline/`（说明见 `_offline/README.md`） |
| 项目 README（技术栈/启动/文档索引） | `README.md` |
| 语料源文件与生成脚本 | `corpus/`（原始 doc 3 份、文字稿、问答 CSV、`build_qa.py`、`build_chunks.py`、来源清单与采集模板） |
| 向量库种子（82 chunk） | `backend/src/main/resources/corpus/kb_seed.jsonl`（由 `corpus/加工产物/build_chunks.py` 生成，可复现） |
| 评测集（76 条） | `backend/scripts/data/rag_eval_set.csv` |
| 后端源码 | `backend/src/main/java/backend/`（`rag/` 检索编排、`risk/` 评分卡与干预、`service/`、`controller/`、`ai/`） |
| 数据库脚本 | `backend/docs/schema.sql`、`schema_upgrade_v1.1 ~ v1.6.sql`、**`schema_upgrade_v1.8.sql`**、`demo_vision_seed.sql`、`demo_region_seed.sql` |
| 前端 | `frontend/src/`（`views/AssistantView.vue` 引用与反馈、`views/AlertsView.vue` 闭环展示、`components/admin/AdminKbPanel.vue`、`AdminRagOpsPanel.vue`、`AdminAlertRulePanel.vue`） |
| 验收/评测脚本 | `backend/scripts/`（`ai_scope_check.py`、`checkin_scope_check.py`、`region_scope_check.py`、`rag_eval.py`、`rag_judge_eval.py`、`alert_rule_check.py`）；`frontend/scripts/`（`verify-v14.mjs`、`flow-check.mjs`、`check-alert.mjs` 等） |
| 评测说明与报告（报告待跑出来） | `backend/docs/eval/README.md`、`backend/docs/eval/rag_eval_report.md`、`rag_judge_report.md` |
| 设计/论文口径文档 | `backend/docs/需求对齐_v1.8.md`（核心）、`AI助手接口说明.md`、`数据库设计文档.md`、`毕设题目审核表_课题简介.md` |

---

## 9. 已知局限（写论文"局限与展望"直接用，别回避）

1. **2026《弱视诊疗指南》与 2021 弱视共识未入库**：语料以 0~6 岁眼保健规范附件4 + 平台 FAQ 为主，4 条应拒答用例待补库复测。
2. **权重与切点是工程设定**：六因子权重、30/50/70 切点有文献线索（漆争艳等 2011：依从性好治愈率 95.2% vs 差 14.3%），但**无真实标签**，未训练预测模型，需康复师访谈 + 真实队列逻辑回归校准。
3. **Rerank/Embedding 依赖百炼账号权限**：`gte-rerank-v2` 未开通会自动退化 RRF 并标 `degraded`；评测报告需如实写"重排启用/未启用"。
4. **患者端 `/assistant` 路由未放开**：仍沿用员工端守卫，患者本人移动端入口属后续优化。
5. **向量库与业务库分离**：MySQL 是唯一真相源，pgvector 只存可重建副本（`kb_vector_store`）；迁移后需重建索引，不能直接拷业务库就跑。
6. **测试数据**：`demo_vision_seed.sql` / `demo_region_seed.sql` 为演示数据；若用真实患者数据，须另行脱敏并补伦理/知情同意说明。

---

## 10. 换机执行记录（做完一项填一行，方便回溯）

| 日期 | 机器/环境 | 做了什么 | 结果/日志位置 | 卡点 |
|---|---|---|---|---|
| 2026-12-24 | 旧机（无 Docker/MySQL/Key） | 编译、空上下文启动冒烟、前端 build、语料入仓、写 HANDOFF | 本文档第 0 节 | 无运行时环境 |
|  |  |  |  |  |
|  |  |  |  |  |

**完成标准（全部打勾才算这轮结束）**
- [ ] `mysql` 顺序执行无报错，`alert_rules` 5 条
- [ ] `docker compose ps` 显示 `rehab-kb-pg` healthy
- [ ] `/ai/status`：`ragEnabled=true`、`vectorEnabled=true`、`kbChunks=82`
- [ ] `kb_vector_store` 行数 = 82
- [ ] 第 4.5 节 6 项冒烟全部符合预期（含 1 条应拒答）
- [ ] `rag_eval_report.md` 有 5 模式对比 + 阈值扫描，`min-score` 已按报告回写
- [ ] `rag_judge_report.md` + 20 条盲评 CSV 已导出
- [ ] `alert_rule_check.py` PASS；`ai_scope_check.py` / `checkin_scope_check.py` / `region_scope_check.py` PASS
- [ ] 前端 E2E 通过
- [ ] 2026 指南（若取得）已入库并复测 4 条应拒答用例
- [ ] 仓库 `git status` 干净、无 `application.yml`/`target`/`node_modules` 入库记录
