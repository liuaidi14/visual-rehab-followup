import { chromium } from 'playwright-core'
import fs from 'node:fs'

const BASE = 'http://127.0.0.1:5173'
const OUT = '.shots'
const U = process.env.APP_USER
const P = process.env.APP_PASS
const ROLE = process.env.APP_ROLE || 'admin'

if (!U || !P) {
  console.error('missing env APP_USER / APP_PASS')
  process.exit(2)
}

const EDGE = [
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
].find((p) => fs.existsSync(p))

if (!EDGE) {
  console.error('no browser')
  process.exit(2)
}

fs.mkdirSync(OUT, { recursive: true })

const errors = []

async function main() {
  const browser = await chromium.launch({ executablePath: EDGE, headless: true })
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 960 }, deviceScaleFactor: 1 })
  const page = await ctx.newPage()

  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(`[console] ${m.text()}`)
  })
  page.on('pageerror', (e) => errors.push(`[pageerror] ${e.message}`))

  // 先取 token，直接写进 localStorage，跳过登录表单的交互细节
  const login = await page.request.post(`${BASE}/api/user/login`, { data: { username: U, password: P } })
  const body = await login.json()
  if (body.code !== 200) throw new Error(`login failed: ${body.msg}`)
  const { token, userId, username, realName, phone, role, hospitalId, departmentId } = body.data

  await page.goto(`${BASE}/login`)
  await page.evaluate(
    ([t, u]) => {
      localStorage.setItem('rehab.token', t)
      localStorage.setItem('rehab.user', JSON.stringify(u))
    },
    [token, { userId, username, realName, phone, role, hospitalId, departmentId }]
  )

  const shots = [
    ['/workbench', 'workbench'],
    ['/assistant', 'assistant'],
    ['/patients', 'patients'],
    ['/followups', 'followups'],
    ['/alerts', 'alerts'],
  ]
  if (Number(role) === 4) {
    shots.push(['/dashboard', 'dashboard'])
    shots.push(['/admin', 'admin-users'])
  }

  for (const [path, name] of shots) {
    await page.goto(`${BASE}${path}`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(900)
    await page.screenshot({ path: `${OUT}/${name}.png`, fullPage: false })
    console.log('shot', name)
  }

  if (Number(role) === 4) {
    // 知识库页签
    await page.goto(`${BASE}/admin`, { waitUntil: 'networkidle' })
    await page.locator('.admin-tab', { hasText: 'AI 知识库' }).click()
    await page.waitForTimeout(800)
    await page.screenshot({ path: `${OUT}/admin-faq.png` })
    console.log('shot admin-faq')

    await page.locator('.admin-tab', { hasText: '医院机构' }).click()
    await page.waitForTimeout(800)
    await page.screenshot({ path: `${OUT}/admin-hospitals.png` })
    console.log('shot admin-hospitals')
  }

  // 患者详情抽屉
  await page.goto(`${BASE}/patients`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  const firstRow = page.locator('.data-table tbody tr').first()
  if (await firstRow.count()) {
    await firstRow.click()
    await page.waitForTimeout(1100)
    await page.screenshot({ path: `${OUT}/patient-drawer.png` })
    console.log('shot patient-drawer')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(400)
  }

  // 随访详情
  await page.goto(`${BASE}/followups`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  const fuRow = page.locator('.data-table tbody tr').first()
  if (await fuRow.count()) {
    await fuRow.click()
    await page.waitForTimeout(1000)
    await page.screenshot({ path: `${OUT}/followup-detail.png` })
    console.log('shot followup-detail')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
  }

  // 预警处理弹窗
  await page.goto(`${BASE}/alerts`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  await page.locator('.chip', { hasText: '未处理' }).count().catch(() => 0)
  const handleBtn = page.locator('.alert-card .btn-primary').first()
  if (await handleBtn.count()) {
    await handleBtn.click()
    await page.waitForTimeout(600)
    await page.screenshot({ path: `${OUT}/alert-handle.png` })
    console.log('shot alert-handle')
    await page.keyboard.press('Escape')
  }

  // 窄屏
  const mobile = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2 })
  const mp = await mobile.newPage()
  await mp.goto(`${BASE}/login`)
  await mp.evaluate(
    ([t, u]) => {
      localStorage.setItem('rehab.token', t)
      localStorage.setItem('rehab.user', JSON.stringify(u))
    },
    [token, { userId, username, realName, phone, role, hospitalId, departmentId }]
  )
  for (const [path, name] of [
    ['/patients', 'mobile-patients'],
    ['/followups', 'mobile-followups'],
  ]) {
    await mp.goto(`${BASE}${path}`, { waitUntil: 'networkidle' })
    await mp.waitForTimeout(800)
    await mp.screenshot({ path: `${OUT}/${name}.png` })
    console.log('shot', name)
  }

  await browser.close()

  if (errors.length) {
    console.log('--- console errors ---')
    errors.slice(0, 12).forEach((e) => console.log(e))
  } else {
    console.log('console clean')
  }
}

main().catch((e) => {
  console.error('FAIL', e.message)
  process.exit(1)
})
