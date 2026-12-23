/**
 * v1.4 验收截图：科研导出、操作日志、看板新指标、病历上传与结案。
 * 直接签一个本地 JWT 写进 localStorage，跳过登录表单（口令不进脚本）。
 */
import { chromium } from 'playwright-core'
import crypto from 'node:crypto'
import fs from 'node:fs'

const BASE = 'http://127.0.0.1:5173'
const OUT = '.shots'
// 与后端 jwt.secret 保持一致，从环境变量注入，不写进仓库
const SECRET = process.env.JWT_SECRET
if (!SECRET) {
  console.error('请先设置 JWT_SECRET 环境变量（与后端 jwt.secret 相同）再运行本脚本')
  process.exit(1)
}

const EDGE = [
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
].find((p) => fs.existsSync(p))

const b64 = (obj) => Buffer.from(JSON.stringify(obj)).toString('base64url')

function token(userId, role) {
  const now = Math.floor(Date.now() / 1000)
  const signing = `${b64({ alg: 'HS256', typ: 'JWT' })}.${b64({ sub: String(userId), role, iat: now, exp: now + 7200 })}`
  const sig = crypto.createHmac('sha256', SECRET).update(signing).digest('base64url')
  return `${signing}.${sig}`
}

const admin = {
  token: token(1, 4),
  user: { userId: 1, username: 'test_doc', realName: '测试管理员', role: 4 },
}
const consultant = {
  token: token(3, 2),
  user: { userId: 3, username: 'test_doc3', realName: '顾问小周', role: 2 },
}

fs.mkdirSync(OUT, { recursive: true })
const errors = []

async function shot(ctx, path, file, actor, fn) {
  const page = await ctx.newPage()
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(`[${file}] ${m.text()}`)
  })
  page.on('pageerror', (e) => errors.push(`[${file}] ${e.message}`))
  await page.addInitScript((s) => {
    localStorage.setItem('rehab.token', s.token)
    localStorage.setItem('rehab.user', JSON.stringify(s.user))
  }, actor)
  await page.goto(BASE + path, { waitUntil: 'networkidle' })
  if (fn) await fn(page)
  await page.screenshot({ path: `${OUT}/${file}.png`, fullPage: true })
  await page.close()
  console.log('shot', file)
}

const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const ctx = await browser.newContext({ viewport: { width: 1440, height: 980 }, deviceScaleFactor: 1 })

await shot(ctx, '/research', 'v14-research', consultant)
await shot(ctx, '/research', 'v14-research-apply', consultant, async (page) => {
  await page.getByRole('button', { name: /申请导出/ }).click()
  await page.waitForTimeout(400)
})
await shot(ctx, '/dashboard', 'v14-dashboard', admin)

// 区域经理（role=5，区域 11 北京）：看板应带区域范围条，患者列表只到本区域
const regionMgr = {
  token: token(8, 5),
  user: { userId: 8, username: 'region_bj', realName: '北京区域经理', role: 5, regionCode: '11' },
}
await shot(ctx, '/dashboard', 'v14-dashboard-region', regionMgr)
await shot(ctx, '/patients', 'v14-patients-region', regionMgr)
// 区域经理打开档案：不应出现结案 / 编辑 / 登记随访 / 上传病历，手机号也不可展开
await shot(ctx, '/patients', 'v14-drawer-region', regionMgr, async (page) => {
  await page.locator('tbody tr').first().click()
  await page.waitForTimeout(700)
})

await shot(ctx, '/admin', 'v14-audit', admin, async (page) => {
  await page.getByRole('button', { name: /操作日志/ }).click()
  await page.waitForTimeout(900)
})

await shot(ctx, '/patients', 'v14-drawer-medical', admin, async (page) => {
  await page.locator('tbody tr').first().click()
  await page.waitForTimeout(700)
  await page.getByRole('button', { name: '病历' }).click()
  await page.waitForTimeout(500)
})

await shot(ctx, '/patients', 'v14-drawer-close', admin, async (page) => {
  await page.locator('tbody tr').first().click()
  await page.waitForTimeout(700)
  await page.getByRole('button', { name: '结案' }).click()
  await page.waitForTimeout(400)
})

// AI 助手：视觉康复口径的欢迎语与推荐问题
const patient = {
  token: token(6, 1),
  user: { userId: 6, username: 'patient01', realName: '陈一诺', role: 1 },
}
await shot(ctx, '/assistant', 'v15-assistant', patient)
// 员工端 AI 助手：点「新建」后是无会话的欢迎态，能看到新的推荐问题
await shot(ctx, '/assistant', 'v15-assistant-welcome', admin, async (page) => {
  await page.getByRole('button', { name: '新建' }).click()
  await page.waitForTimeout(600)
})
// 顾问端档案时间线：患者自助打卡应显示为「患者打卡」而不是「其他随访」
await shot(ctx, '/patients', 'v16-drawer-timeline', admin, async (page) => {
  await page.locator('tbody tr').first().click()
  await page.waitForTimeout(700)
  await page.getByRole('button', { name: /随访记录/ }).click()
  await page.waitForTimeout(600)
})
await shot(ctx, '/m', 'v16-patient-home', patient)
// 真实点一次打卡：验证前端字段名与后端一致，提交后当天不能再提（跑完需清理当天自报记录）
await shot(ctx, '/m', 'v16-patient-home-done', patient, async (page) => {
  await page.getByRole('button', { name: '完成一部分' }).click()
  await page.getByRole('button', { name: '基本做到' }).click()
  await page.getByRole('button', { name: '1-2 小时' }).click()
  await page.getByRole('button', { name: '记下今天' }).click()
  await page.waitForTimeout(1500)
})
await shot(ctx, '/m/scales', 'v16-patient-scales', patient)

// 后台知识库分类：应是训练方案 / 用眼生活 / 心理与家庭 / 事务办理
await shot(ctx, '/admin', 'v15-faq', admin, async (page) => {
  await page.getByRole('button', { name: /知识库/ }).click()
  await page.waitForTimeout(900)
})

// 工作台右侧「眼部急症处置三步」+ 急救电话
await shot(ctx, '/workbench', 'v16-workbench-crisis', consultant)

await browser.close()
console.log(errors.length ? `发现 ${errors.length} 个前端错误:\n` + errors.join('\n') : '无前端报错')
