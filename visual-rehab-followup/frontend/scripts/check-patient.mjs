import { chromium } from 'playwright-core'
import fs from 'node:fs'

const BASE = 'http://127.0.0.1:5173'
const OUT = '.shots'
const U = process.env.APP_USER
const P = process.env.APP_PASS
if (!U || !P) process.exit(2)

const EDGE = [
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
].find((p) => fs.existsSync(p))
if (!EDGE) process.exit(2)

fs.mkdirSync(OUT, { recursive: true })
const log = (...a) => console.log(...a)

async function main() {
  const browser = await chromium.launch({ executablePath: EDGE, headless: true })
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 960 } })
  const page = await ctx.newPage()
  const errors = []
  page.on('console', (m) => m.type() === 'error' && errors.push(m.text()))
  page.on('pageerror', (e) => errors.push(e.message))

  const r = await page.request.post(`${BASE}/api/user/login`, { data: { username: U, password: P } })
  const { data } = await (await r.json())
  await page.goto(`${BASE}/login`)
  const u = {
    userId: data.userId,
    username: data.username,
    realName: data.realName,
    phone: data.phone,
    role: data.role,
    hospitalId: data.hospitalId,
    departmentId: data.departmentId,
  }
  await page.evaluate(
    ([t, user]) => {
      localStorage.setItem('rehab.token', t)
      localStorage.setItem('rehab.user', JSON.stringify(user))
    },
    [data.token, u]
  )

  // 1. 患者抽屉四个页签
  await page.goto(`${BASE}/patients`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.locator('.data-table tbody tr').first().click()
  await page.waitForTimeout(900)
  for (const [label, name] of [
    ['随访记录', 'drawer-followups'],
    ['病历', 'drawer-medical'],
    ['量表', 'drawer-scales'],
  ]) {
    const tab = page.locator('.drawer .tab', { hasText: label }).first()
    if (await tab.count()) {
      await tab.click()
      await page.waitForTimeout(900)
      await page.screenshot({ path: `${OUT}/${name}.png` })
      log('shot', name)
    } else {
      log('missing tab', label)
    }
  }

  // 2. 抽屉里点「量表评测」看弹窗
  const scaleBtn = page.locator('.drawer button', { hasText: '量表评测' }).first()
  if (await scaleBtn.count()) {
    await scaleBtn.click()
    await page.waitForTimeout(900)
    await page.screenshot({ path: `${OUT}/scale-dialog.png` })
    log('shot scale-dialog')
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
  } else {
    log('missing 量表评测 button')
  }

  await page.keyboard.press('Escape')
  await page.waitForTimeout(400)

  // 3. 新建患者表单
  await page.locator('.btn', { hasText: '新建患者' }).first().click()
  await page.waitForTimeout(600)
  await page.screenshot({ path: `${OUT}/patient-form.png` })
  log('shot patient-form')

  // 填最小必填项后提交
  const stamp = String(Date.now()).slice(-6)
  await page.locator('.modal input.input').first().fill(`联调患者${stamp}`)
  const phoneInput = page.locator('.modal input[placeholder*="手机"]').first()
  if (await phoneInput.count()) await phoneInput.fill(`139${stamp}00`.slice(0, 11))
  // 主诊断是必填项，不填会被前端拦下
  const disease = page.locator('.modal input[placeholder*="抑郁"]').first()
  if (await disease.count()) await disease.fill('抑郁症')
  await page.waitForTimeout(200)
  const submit = page.locator('.modal .btn-primary', { hasText: /保存|创建/ }).first()
  await submit.click()
  await page.waitForTimeout(1600)
  const bodyText = await page.locator('body').innerText()
  log('created?', bodyText.includes(`联调患者${stamp}`))
  await page.screenshot({ path: `${OUT}/patient-created.png` })
  log('shot patient-created')

  // 4. 随访登记：搜索患者
  await page.goto(`${BASE}/followups`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(500)
  await page.locator('.btn', { hasText: '登记随访' }).first().click()
  await page.waitForTimeout(700)
  const search = page.locator('.modal input.input').first()
  if (await search.count()) {
    await search.fill('联调患者')
    await page.waitForTimeout(1200)
  }
  await page.screenshot({ path: `${OUT}/followup-create.png` })
  log('shot followup-create')

  // 真正提交一条随访，验证写库 + 列表刷新 + 统计卡变化
  const option = page.locator('.modal .option', { hasText: '联调患者' }).first()
  if (await option.count()) {
    await option.click()
    await page.waitForTimeout(400)
  } else {
    log('no patient option to pick')
  }
  const summary = page.locator('.modal textarea').first()
  if (await summary.count()) await summary.fill('自动化联调：情绪平稳，睡眠 6 小时，已提醒按时服药')
  await page.waitForTimeout(200)
  await page.locator('.modal .btn-primary', { hasText: '保存随访' }).first().click()
  await page.waitForTimeout(1800)
  const after = await page.locator('body').innerText()
  log('followup saved?', after.includes('自动化联调'))
  await page.screenshot({ path: `${OUT}/followup-saved.png` })
  log('shot followup-saved')

  await browser.close()
  log(errors.length ? `errors: ${errors.slice(0, 5).join(' | ')}` : 'console clean')
}

main().catch((e) => {
  console.error('FAIL', e.message)
  process.exit(1)
})
