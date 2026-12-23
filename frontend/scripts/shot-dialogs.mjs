/**
 * 交互自查：会话抽屉 / 随访登记 / 预警处理弹窗 / 移动端布局
 *   node scripts/shot-dialogs.mjs
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'

const BASE = process.env.BASE || 'http://127.0.0.1:5173'
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
mkdirSync('.shots', { recursive: true })

async function login(username) {
  const res = await fetch(`${BASE}/api/user/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password: '123456' }),
  })
  const json = await res.json()
  return json.data.token
}

const token = await login('ai_test')
const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const context = await browser.newContext({ viewport: { width: 1440, height: 900 } })
const page = await context.newPage()
const errors = []
page.on('pageerror', (e) => errors.push(e.message))

await page.goto(`${BASE}/login`)
await page.evaluate((t) => {
  localStorage.setItem('rehab.token', t)
  localStorage.setItem('rehab.user', JSON.stringify({ userId: 4, username: 'ai_test', role: 2 }))
}, token)
await page.goto(`${BASE}/workbench`)
await page.waitForSelector('.todo')

const step = async (name, fn) => {
  try {
    await fn()
    console.log(`ok   ${name}`)
  } catch (e) {
    console.log(`FAIL ${name}: ${e.message}`)
  }
}

await step('会话抽屉', async () => {
  await page.locator('.chip', { hasText: 'AI 转人工' }).click()
  await page.waitForTimeout(500)
  await page.locator('.todo .btn-primary').first().click()
  await page.waitForSelector('.drawer', { timeout: 8000 })
  await page.waitForTimeout(600)
  const count = await page.locator('.drawer .msg').count()
  console.log(`     消息条数: ${count}`)
  await page.screenshot({ path: '.shots/drawer.png' })
  await page.locator('.drawer .icon-btn').click()
  await page.waitForTimeout(300)
})

await step('预警处理弹窗', async () => {
  await page.locator('.chip', { hasText: '异常预警' }).click()
  await page.waitForTimeout(500)
  await page.locator('.todo .btn-primary').first().click()
  await page.waitForSelector('.modal', { timeout: 8000 })
  await page.waitForTimeout(350)
  await page.screenshot({ path: '.shots/alert-dialog.png' })
  await page.locator('.modal .btn-ghost').click()
  await page.waitForTimeout(250)
})

await step('随访登记', async () => {
  await page.locator('.chip', { hasText: '随访计划' }).click()
  await page.waitForTimeout(600)
  const buttons = page.locator('.todo .btn-primary')
  const n = await buttons.count()
  console.log(`     随访待办: ${n}`)
  await buttons.first().click()
  await page.waitForSelector('.modal', { timeout: 8000 })
  await page.fill('.modal textarea', '电话随访：睡眠较前改善，每晚可睡 5 小时，未诉不适，已提醒按时服药')
  await page.locator('.modal .seg-item', { hasText: '电话' }).click()
  await page.locator('.score-item').nth(3).click()
  await page.waitForTimeout(300)
  await page.screenshot({ path: '.shots/followup-dialog.png' })
  await page.getByRole('button', { name: '保存随访' }).click()
  await page.waitForSelector('.toast', { timeout: 8000 })
  console.log(`     toast: ${(await page.locator('.toast-msg').first().innerText()).trim()}`)
  await page.waitForTimeout(600)
  await page.screenshot({ path: '.shots/workbench-after-followup.png' })
})

await step('移动端工作台', async () => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto(`${BASE}/workbench`)
  await page.waitForSelector('.todo')
  await page.waitForTimeout(500)
  await page.screenshot({ path: '.shots/mobile-workbench.png' })
})

await step('移动端助手', async () => {
  await page.goto(`${BASE}/assistant`)
  await page.waitForSelector('.welcome')
  await page.waitForTimeout(400)
  await page.screenshot({ path: '.shots/mobile-assistant.png' })
})

console.log(`pageerror: ${errors.length ? errors.join(' | ') : 'none'}`)
await browser.close()
