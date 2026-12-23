import { chromium } from 'playwright-core'
import fs from 'node:fs'

const BASE = 'http://127.0.0.1:5173'
const U = process.env.APP_USER
const P = process.env.APP_PASS
if (!U || !P) process.exit(2)
const EDGE = [
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
].find((p) => fs.existsSync(p))
fs.mkdirSync('.shots', { recursive: true })

const main = async () => {
  const browser = await chromium.launch({ executablePath: EDGE, headless: true })
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 960 } })
  const page = await ctx.newPage()
  const errors = []
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('console', (m) => m.type() === 'error' && errors.push(m.text()))

  const r = await page.request.post(`${BASE}/api/user/login`, { data: { username: U, password: P } })
  const { data } = await r.json()
  await page.goto(`${BASE}/login`)
  await page.evaluate(
    ([t, user]) => {
      localStorage.setItem('rehab.token', t)
      localStorage.setItem('rehab.user', JSON.stringify(user))
    },
    [
      data.token,
      {
        userId: data.userId,
        username: data.username,
        realName: data.realName,
        phone: data.phone,
        role: data.role,
        hospitalId: data.hospitalId,
        departmentId: data.departmentId,
      },
    ]
  )

  await page.goto(`${BASE}/alerts`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)

  const before = await page.locator('.alert-card').count()
  await page.locator('.alert-card .btn-primary').first().click()
  await page.waitForTimeout(500)

  // 先空提交，看校验
  await page.locator('.modal .btn-primary').first().click()
  await page.waitForTimeout(400)
  const emptyWarn = (await page.locator('.modal').innerText()).includes('请填写处置说明')
  console.log('empty remark blocked?', emptyWarn)

  await page.locator('.modal textarea').first().fill('自动化联调：已电话联系本人及家属，确认安全，安排明日上午门诊复诊')
  await page.locator('.modal .btn-primary').first().click()
  await page.waitForTimeout(1600)

  const text = await page.locator('body').innerText()
  console.log('handled toast?', text.includes('预警已标记处理'))
  console.log('handled mark?', text.includes('已处理'))
  await page.screenshot({ path: '.shots/alert-handled.png' })

  // 切到「已处理」页签看留痕
  await page.locator('.tab', { hasText: '已处理' }).first().click()
  await page.waitForTimeout(1000)
  await page.screenshot({ path: '.shots/alert-done-tab.png' })
  const doneText = await page.locator('body').innerText()
  console.log('remark kept?', doneText.includes('自动化联调'))

  // 手动扫描（管理员）
  const scanBtn = page.locator('.btn', { hasText: '手动扫描' })
  if (await scanBtn.count()) {
    await scanBtn.first().click()
    await page.waitForTimeout(2200)
    const t2 = await page.locator('body').innerText()
    console.log('scan toast?', /扫描完成/.test(t2))
  } else {
    console.log('no scan button (not admin)')
  }

  console.log('before cards', before)
  await browser.close()
  console.log(errors.length ? `errors: ${errors.slice(0, 4).join(' | ')}` : 'console clean')
}

main().catch((e) => {
  console.error('FAIL', e.message)
  process.exit(1)
})
