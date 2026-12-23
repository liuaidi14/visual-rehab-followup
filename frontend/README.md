# 心屿 · 康复随访前端

精神科康复随访平台的 Web 前端，对接同仓库的 Spring Boot 后端（`../backend`，默认 `http://localhost:8080`）。

## 技术栈

- Vue 3（`<script setup>`）+ Vite 5 + vue-router 4
- 无 UI 组件库，样式为手写设计系统（`src/styles/main.css`）
- 数据层：原生 `fetch` 封装，SSE 用 `ReadableStream` 手工解析，WebSocket 用浏览器原生 API
- 依赖只有 `vue` / `vue-router`，构建产物 gzip 后约 51 KB

## 启动

```bash
# 1. 后端（另开一个终端）
cd ../backend && mvn spring-boot:run

# 2. 前端
npm install
npm run dev          # http://127.0.0.1:5173
```

开发环境由 Vite 代理转发，前端代码里统一用 `/api` 前缀：

| 前端路径 | 实际转发到 |
| --- | --- |
| `/api/**` | `http://localhost:8080/**`（去掉 `/api`） |
| `/ws/**` | `ws://localhost:8080/ws/**` |

测试账号（开发环境登录页有快捷填入）：`ai_test / 123456`（随访顾问）、`test_doc / 123456`（管理员）。

## 页面

| 路由 | 页面 | 可见角色 | 内容 |
| --- | --- | --- | --- |
| `/login` | 登录 | 未登录 | 左品牌右表单，开发环境带测试账号快捷填入 |
| `/workbench` | 工作台 | 顾问 / 医生 / 管理员 | 6 张概览卡 + 待办聚合流 + 实时事件面板 |
| `/assistant` | AI 心理助手 | 全部登录用户 | 会话列表 + SSE 流式对话 + 危机提示条 + 转人工 |
| `/patients` | 患者档案 | 顾问 / 医生 / 管理员 | 筛选分页表格；详情抽屉四个页签（档案 / 随访 / 病历 / 量表）；新增与编辑 |
| `/followups` | 随访记录 | 顾问 / 医生 / 管理员 | 6 张统计卡 + 时间范围筛选 + 详情抽屉 + 登记随访 |
| `/alerts` | 预警中心 | 顾问 / 医生 / 管理员 | 全部 / 未处理 / 已处理页签 + 处理留痕 + 管理员手动扫描 |
| `/dashboard` | 数据看板 | 管理员 | 概览卡 + 随访/新增患者趋势 + 病种环形 + 随访方式与顾问排名 + 机构对比 |
| `/admin` | 系统管理 | 管理员 | 账号管理（启停 / 重置密码 / 离职转移）、AI 知识库、医院机构 |
| `/m/home` | 我的康复 | 患者 | 下次随访倒计时 + 每日打卡（情绪 / 睡眠 / 服药）+ 快捷入口 + 最近自评 |
| `/m/records` | 我的记录 | 患者 | 未完成的随访计划 + 随访记录时间轴（含自己上报的条目） |
| `/m/scales` | 自评量表 | 患者 | 量表列表 + 逐题作答 + 结果页 + 历史自评 |
| `/m/me` | 我的 | 患者 | 档案摘要、随访顾问与主治医生（可拨号）、隐私说明、退出登录 |

角色见 `src/stores/session.js` 的 `ROLE_NAMES`：1 患者、2 随访顾问、3 医生、4 管理员。

**两套外壳**：员工端走 `AppShell`（左侧导航），患者端走 `PatientLayout`（顶部问候 + 底部四个 tab，`max-width: 480px` 居中，手机优先）。
登录后按角色分流：患者 → `/m/home`，员工 → `/workbench`。
路由守卫在 `src/router.js`：`patientOnly` 挡员工、`requiresWorkbench` 挡患者、`requiresAdmin` 挡非管理员，被挡时回落到该角色能访问的首页，不留白屏。

## 患者端

患者资料不通过前端参数传递——`/portal/*` 的患者身份由后端用 `token → users.id → patients.user_id` 反查，
前端连 `patientId` 都不传（见 `src/lib/api.js` 的 `portalApi`）。配套的后端约束：

- `/portal/**` 只对 `role=1` 开放，员工访问返回 403；患者访问 `/patient`、`/followup`、`/alert` 等员工接口同样 403。
- 患者能看到的是另一套 VO（`PortalFollowupVO`），不含内部备注、异常标记、逐题明细。
- 打卡和自评会写进 `followup_records`（`followup_type=4` 患者自报），情绪 ≤2 分或自述停药、量表结果为重度时，
  自动落 `alert_records(type=3)` 并实时推给责任顾问；同一天重复打卡会被拦。

## 与后端的约定

**SSE**（`POST /ai/chat/stream`）：`event: meta / delta / done / error`，`data` 是 JSON 字符串。
EventSource 只能发 GET，所以这里用 `fetch` + `ReadableStream` 解析帧，并兼容 `\r\n`（见 `src/lib/http.js`）。

**WebSocket**：`/ws/workbench?token=<JWT>`。浏览器原生 WebSocket 不能自定义请求头，token 只能走查询参数；
连接后客户端每 25s 发 `{"type":"ping"}`，70s 收不到任何消息就重连（1s→15s 退避）。
后端只推「发生了什么」（`alert` / `ai_transfer` / `todo_refresh`），页面自己重拉待办，不维护第二套聚合口径。
患者角色不建立连接（工作台接口本身也对其关闭）。

## 生产部署

```bash
npm run build        # 产物在 dist/
```

`dist/` 交给 nginx，并把 `/api`、`/ws` 反代到后端：

```nginx
server {
    listen 80;
    server_name rehab.example.com;
    root /var/www/rehab/dist;

    location / {
        try_files $uri $uri/ /index.html;   # history 路由
    }
    location /api/ {
        proxy_pass http://127.0.0.1:8080/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        # SSE：关掉缓冲，否则要等整段回复生成完才一次性吐出
        proxy_buffering off;
        proxy_read_timeout 180s;
    }
    location /ws/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_read_timeout 300s;
    }
}
```

如果前后端不同域，用 `VITE_API_BASE` / `VITE_WS_BASE` 指定后端地址，并让后端放开对应 CORS。

## 自查脚本

需要先 `npm run dev`（脚本默认连 5173）：

```bash
node scripts/shot.mjs            # 登录 → 工作台 → 流式对话 → 危机提示，截图到 .shots/
node scripts/realtime-check.mjs  # 管理员收推送：toast / 事件流 / 待办数量
node scripts/flow-check.mjs      # 标记跟进、转人工、窄屏会话列表
node scripts/ws-probe.mjs <token> 12   # 命令行看 WebSocket 原始事件
```

脚本用本机已安装的 Edge（`playwright-core`，不额外下载浏览器）。

- `scripts/shot-pages.mjs`：八个页面 + 患者抽屉 + 随访详情 + 预警处理 + 390px 窄屏全量截图，账号从 `APP_USER` / `APP_PASS` 读，不写死在仓库里。
- `scripts/check-patient.mjs`：抽屉四页签、量表评测弹窗、新建患者（含必填校验）、登记随访全链路提交。
- `scripts/check-alert.mjs`：处理预警的必填校验、写留痕、切页签复核、手动扫描。
- `scripts/patient-check.mjs`：患者端全流程（登录分流 → 打卡 → 记录 → 逐题自评 → 结果 → 我的 → 访问员工页被回落），
  账号从 `PATIENT_USER` / `PATIENT_PASS` 读，默认 `patient01`。

运行方式：`APP_USER=xxx APP_PASS=xxx node scripts/shot-pages.mjs`（需要本机已装 Edge 或 Chrome，用 `playwright-core` 直接借浏览器，不下载内核）。

## 已知限制

- WebSocket 的 token 在 URL 里，会进 access log；后续后端应改为一次性短票（`/ws/ticket`）
- 会话列表一次取 30 条，未做滚动分页
- 无 i18n、无暗色主题
