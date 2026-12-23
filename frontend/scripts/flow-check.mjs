/**
 * 业务流程自查：
 *   1. 工作台抽屉里「标记已跟进」后，待办数量应下降
 *   2. 助手页「转人工」后，会话状态应变成「已转人工」
 *   3. 窄屏下会话列表可以唤出
 *
 *   node scripts/flow-check.mjs
 */
import { chromium } from 'playwright-core'

const BASE = process.env.BASE || 'http://127.0.0.1:5173'
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'

async function login(username) {
  const res = await fetch(`${BASE}/api/user/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password: '123456' }),
  })
  return (await res.json()).data.token
}

const token = await login('ai_test')
const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const errors = []
page.on('pageerror', (e) => errors.push(e.message))

await page.goto(`${BASE}/login`)
await page.evaluate((t) => {
  localStorage.setItem('rehab.token', t)
  localStorage.setItem('rehab.user', JSON.stringify({ userId: 4, username: 'ai_test', role: 2 }))
}, token)

const step = async (name, fn) => {
  try {
    await fn()
    console.log(`ok   ${name}`)
  } catch (e) {
    console.log(`FAIL ${name}: ${e.message}`)
  }
}

await step('标记 AI 转人工已跟进', async () => {
  await page.goto(`${BASE}/workbench`)
  await page.waitForSelector('.todo')
  const before = await page.locator('.stat-card', { hasText: 'AI 转人工待跟进' }).locator('.stat-value').innerText()
  await page.locator('.chip', { hasText: 'AI 转人工' }).click()
  await page.waitForTimeout(500)
  await page.locator('.todo .btn-primary').first().click()
  await page.waitForSelector('.drawer', { timeout: 8000 })
  await page.getByRole('button', { name: '标记已跟进' }).click()
  await page.waitForSelector('.toast', { timeout: 8000 })
  await page.waitForTimeout(900)
  const after = await page.locator('.stat-card', { hasText: 'AI 转人工待跟进' }).locator('.stat-value').innerText()
  console.log(`     待跟进: ${before.trim()} → ${after.trim()}`)
  if (Number(after) >= Number(before)) throw new Error('待跟进数量没有下降')
  const drawer = await page.locator('.drawer').count()
  if (drawer) throw new Error('抽屉没有关闭')
})

await step('助手页转人工', async () => {
  await page.goto(`${BASE}/assistant`)
  await page.waitForSelector('.composer-input')
  await page.locator('.btn-primary', { hasText: '新建' }).click()
  await page.fill('.composer-input', '我想找顾问聊一下复诊安排')
  await page.keyboard.press('Enter')
  await page.waitForSelector('.bubble-ai', { timeout: 15000 })
  await page.waitForTimeout(2500)
  await page.locator('.chat-actions .btn-ghost').first().click()
  await page.waitForSelector('.modal textarea')
  await page.fill('.modal textarea', '用户希望电话沟通复诊安排')
  await page.getByRole('button', { name: '确认转人工' }).click()
  await page.waitForSelector('.chat-title-main .badge-red', { timeout: 8000 })
  const badge = await page.locator('.chat-title-main .badge-red').innerText()
  console.log(`     会话状态: ${badge.trim()}`)
  await page.screenshot({ path: '.shots/assistant-transferred.png' })
})

await step('窄屏唤出会话列表', async () => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(400)
  await page.locator('.list-toggle').click()
  await page.waitForSelector('.conv-panel', { state: 'visible', timeout: 5000 })
  await page.waitForTimeout(300)
  await page.screenshot({ path: '.shots/mobile-conversations.png' })
})

console.log(`pageerror: ${errors.length ? errors.join(' | ') : 'none'}`)
await browser.close()
