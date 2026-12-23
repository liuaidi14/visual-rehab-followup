/**
 * 患者端（/m）端到端自查：用本机 Edge，不下载浏览器
 *
 *   node scripts/patient-check.mjs
 *
 * 覆盖：患者登录分流 → 首页打卡 → 随访记录 → 量表自评全流程 → 我的 → 员工页越权回落
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'

const BASE = process.env.BASE || 'http://127.0.0.1:5173'
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
const USER = process.env.PATIENT_USER || 'patient01'
const PASS = process.env.PATIENT_PASS || '123456'
const OUT = '.shots'
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const context = await browser.newContext({
  viewport: { width: 390, height: 844 },
  deviceScaleFactor: 2,
  isMobile: true,
  hasTouch: true,
  locale: 'zh-CN',
})
const page = await context.newPage()

const problems = []
page.on('console', (m) => {
  if (m.type() === 'error') problems.push(`console: ${m.text()}`)
})
page.on('pageerror', (e) => problems.push(`pageerror: ${e.message}`))

const step = async (name, fn) => {
  try {
    await fn()
    console.log(`ok   ${name}`)
  } catch (e) {
    console.log(`FAIL ${name}: ${e.message}`)
    await page.screenshot({ path: `${OUT}/patient-fail-${name.replace(/\s+/g, '-')}.png` }).catch(() => {})
  }
}

await step('登录页 → 患者分流', async () => {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.fill('#username', USER)
  await page.fill('#password', PASS)
  await page.click('button[type=submit]')
  await page.waitForURL('**/m/home', { timeout: 8000 })
  // 等欢迎 toast 淡出，别挡住首页问候语
  await page.waitForTimeout(4700)
})

await step('首页截图', async () => {
  await page.screenshot({ path: `${OUT}/patient-home.png` })
})

await step('每日打卡', async () => {
  const card = page.locator('.checkin')
  if (await page.locator('.checkin .badge', { hasText: '已记录' }).count()) {
    console.log('     （今天已打卡，跳过填报）')
    return
  }
  await card.locator('.opt', { hasText: '很低落' }).click()
  await card.locator('.opt', { hasText: '一般' }).click()
  await card.locator('.opt', { hasText: '按时服药' }).click()
  await card.locator('textarea').fill('今天愿意出门走走，但心里还是空落落的')
  await page.waitForTimeout(200)
  await page.screenshot({ path: `${OUT}/patient-checkin-form.png`, fullPage: true })
  await card.locator('button', { hasText: '记下今天' }).click()
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/patient-checkin-done.png`, fullPage: true })
  const recorded = await page.locator('.checkin .badge', { hasText: '已记录' }).count()
  if (!recorded) throw new Error('提交后没有出现「已记录」状态')
})

await step('随访记录页', async () => {
  await page.click('.m-tab:has-text("记录")')
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${OUT}/patient-records.png`, fullPage: true })
})

await step('量表自评全流程', async () => {
  await page.click('.m-tab:has-text("自评")')
  await page.waitForTimeout(700)
  await page.screenshot({ path: `${OUT}/patient-scales.png`, fullPage: true })
  await page.locator('.scale-card').first().click()
  await page.waitForTimeout(400)
  for (let i = 0; i < 7; i += 1) {
    const opt = page.locator('.quiz-opt').nth(i === 3 ? 1 : i === 5 ? 2 : 0)
    await opt.click()
    await page.waitForTimeout(180)
  }
  await page.screenshot({ path: `${OUT}/patient-quiz.png`, fullPage: true })
  await page.locator('.quiz-foot button', { hasText: '提交自评' }).click()
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/patient-result.png`, fullPage: true })
  await page.locator('.result button', { hasText: '知道了' }).click()
  await page.waitForTimeout(500)
})

await step('我的页', async () => {
  await page.click('.m-tab:has-text("我的")')
  await page.waitForTimeout(700)
  await page.screenshot({ path: `${OUT}/patient-me.png`, fullPage: true })
})

await step('员工页越权回落', async () => {
  await page.goto(`${BASE}/workbench`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  if (!page.url().includes('/m/home')) throw new Error(`患者访问 /workbench 未回落，当前 ${page.url()}`)
})

await step('桌面宽度呈现', async () => {
  const wide = await context.newPage()
  await wide.setViewportSize({ width: 1280, height: 900 })
  await wide.goto(`${BASE}/m/home`, { waitUntil: 'networkidle' })
  await wide.waitForTimeout(600)
  await wide.screenshot({ path: `${OUT}/patient-desktop.png` })
  await wide.close()
})

await browser.close()

console.log(problems.length ? `\n控制台问题 ${problems.length} 条：` : '\n控制台 0 报错')
problems.slice(0, 10).forEach((p) => console.log('  -', p))
