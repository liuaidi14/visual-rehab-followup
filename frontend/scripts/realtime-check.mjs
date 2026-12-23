/**
 * 实时推送端到端自查：
 *   1. 浏览器用管理员账号登录，停在工作台
 *   2. 用另一个账号（随访顾问）发起一条高风险对话
 *   3. 断言管理员页面收到了 toast、事件流，并自动刷新了待办
 *
 *   node scripts/realtime-check.mjs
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
  const json = await res.json()
  if (json.code !== 200) throw new Error(`${username} 登录失败: ${json.msg}`)
  return json.data.token
}

const adminToken = await login('test_doc')
const consultantToken = await login('ai_test')

const browser = await chromium.launch({ executablePath: EDGE, headless: true })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const errors = []
page.on('pageerror', (e) => errors.push(e.message))

await page.goto(`${BASE}/login`)
await page.evaluate((token) => {
  localStorage.setItem('rehab.token', token)
  localStorage.setItem(
    'rehab.user',
    JSON.stringify({ userId: 1, username: 'test_doc', role: 4 })
  )
}, adminToken)
await page.goto(`${BASE}/workbench`)
await page.waitForSelector('.todo', { timeout: 10000 })
await page.waitForTimeout(1200)

const online = await page.locator('.conn-meta .meta-row strong').first().innerText()
const status = await page.locator('.conn-pill').innerText()
console.log(`连接状态=${status.trim()} 在线人数=${online}`)

// 顾问发一条危机表达：没有绑定患者 → 推给管理员
await fetch(`${BASE}/api/ai/chat/stream`, {
  method: 'POST',
  headers: {
    'Content-Type': 'application/json',
    Authorization: `Bearer ${consultantToken}`,
  },
  body: JSON.stringify({ content: '我不想活了，真的撑不住了' }),
})

await page.waitForSelector('.toast', { timeout: 15000 })
await page.waitForSelector('.feed-item', { timeout: 15000 })
await page.waitForTimeout(1200)

const toastText = (await page.locator('.toast-msg').first().innerText()).replace(/\s+/g, ' ')
const feedText = (await page.locator('.feed-item').first().innerText()).replace(/\s+/g, ' ')
const badge = await page.locator('.nav-badge').first().innerText()

console.log(`toast: ${toastText}`)
console.log(`feed : ${feedText}`)
console.log(`nav  : ${badge}`)

await page.screenshot({ path: '.shots/workbench-realtime.png' })

console.log(`pageerror: ${errors.length ? errors.join(' | ') : 'none'}`)
await browser.close()
