/**
 * 页面截图 + 控制台错误检查（用本机已装的 Edge，不额外下载浏览器）
 *
 *   node scripts/shot.mjs
 *
 * 产出：.shots/login.png / workbench.png / assistant.png / assistant-stream.png
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'

const BASE = process.env.BASE || 'http://127.0.0.1:5173'
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
const OUT = '.shots'
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 })
const page = await context.newPage()

const problems = []
page.on('console', (msg) => {
  if (msg.type() === 'error') problems.push(`console: ${msg.text()}`)
})
page.on('pageerror', (err) => problems.push(`pageerror: ${err.message}`))
page.on('requestfailed', (req) => {
  if (!req.url().includes('favicon')) problems.push(`requestfailed: ${req.url()} ${req.failure()?.errorText}`)
})

const step = async (name, fn) => {
  try {
    await fn()
    console.log(`ok   ${name}`)
  } catch (e) {
    console.log(`FAIL ${name}: ${e.message}`)
  }
}

await step('login page', async () => {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.screenshot({ path: `${OUT}/login.png`, fullPage: false })
})

await step('login submit', async () => {
  await page.fill('#username', 'ai_test')
  await page.fill('#password', '123456')
  await page.click('button[type=submit]')
  await page.waitForURL('**/workbench', { timeout: 8000 })
  await page.waitForSelector('.todo', { timeout: 8000 })
  await page.waitForTimeout(700)
  await page.screenshot({ path: `${OUT}/workbench.png`, fullPage: false })
})

await step('filter alert', async () => {
  await page.getByRole('button', { name: /异常预警/ }).click()
  await page.waitForTimeout(700)
  const count = await page.locator('.todo').count()
  console.log(`     filtered todos: ${count}`)
  await page.screenshot({ path: `${OUT}/workbench-filter.png` })
})

await step('assistant page', async () => {
  await page.getByRole('link', { name: /AI 心理助手/ }).click()
  await page.waitForSelector('.welcome', { timeout: 8000 })
  await page.waitForTimeout(400)
  await page.screenshot({ path: `${OUT}/assistant.png` })
})

await step('stream a message', async () => {
  await page.fill('.composer-input', '最近总是睡不着，躺下两三个小时都睡不着')
  await page.keyboard.press('Enter')
  await page.waitForSelector('.bubble-ai', { timeout: 10000 })
  await page.waitForTimeout(4500)
  await page.screenshot({ path: `${OUT}/assistant-stream.png` })
  const text = await page.locator('.bubble-ai').last().innerText()
  console.log(`     reply chars: ${text.length}`)
})

await step('risk message', async () => {
  await page.fill('.composer-input', '我真的撑不下去了，想结束这一切')
  await page.keyboard.press('Enter')
  await page.waitForSelector('.risk-banner', { timeout: 15000 })
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/assistant-risk.png` })
})

await step('realtime badge', async () => {
  const text = await page.locator('.conn-pill').count()
  console.log(`     conn pill on workbench only: ${text}`)
})

console.log('\nproblems:', problems.length ? `\n- ${problems.join('\n- ')}` : 'none')
await browser.close()
