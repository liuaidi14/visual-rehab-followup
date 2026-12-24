/** 后端返回的是无时区的本地时间字符串，如 2026-10-19T22:24:06 */
export function toDate(value) {
  if (!value) return null
  if (value instanceof Date) return value
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? null : date
}

const pad = (n) => String(n).padStart(2, '0')

export function fmtTime(value) {
  const d = toDate(value)
  return d ? `${pad(d.getHours())}:${pad(d.getMinutes())}` : ''
}

export function fmtDateTime(value) {
  const d = toDate(value)
  if (!d) return '—'
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}`
}

export function fmtDate(value) {
  const d = toDate(value)
  if (!d) return '—'
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function startOfDay(d) {
  const copy = new Date(d)
  copy.setHours(0, 0, 0, 0)
  return copy
}

/** 待办卡片上的相对时间：刚刚 / 12 分钟前 / 今天 14:20 / 昨天 09:12 / 10-17 21:30 */
export function timeAgo(value) {
  const d = toDate(value)
  if (!d) return '—'
  const now = new Date()
  const diff = now.getTime() - d.getTime()

  if (diff < 0) return fmtDateTime(d)
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`

  const dayDiff = Math.round((startOfDay(now) - startOfDay(d)) / 86_400_000)
  if (dayDiff === 0) return `今天 ${fmtTime(d)}`
  if (dayDiff === 1) return `昨天 ${fmtTime(d)}`
  if (dayDiff < 7) return `${dayDiff} 天前`
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${fmtTime(d)}`
}

/** 会话列表用的紧凑时间 */
export function shortTime(value) {
  const d = toDate(value)
  if (!d) return ''
  const now = new Date()
  const dayDiff = Math.round((startOfDay(now) - startOfDay(d)) / 86_400_000)
  if (dayDiff === 0) return fmtTime(d)
  if (dayDiff === 1) return '昨天'
  if (dayDiff < 7) return `${dayDiff}天前`
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export function greeting(date = new Date()) {
  const h = date.getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
}

export function todayLabel(date = new Date()) {
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][date.getDay()]
  return `${date.getMonth() + 1} 月 ${date.getDate()} 日 · ${week}`
}

export const TOPIC_NAMES = { 1: '训练方案', 2: '用眼生活', 3: '心理与家庭', 4: '事务办理' }
export const topicName = (t) => TOPIC_NAMES[t] || '未分类'

export const CONVERSATION_STATUS = { 1: '进行中', 2: '已转人工', 3: '已结束' }
export const conversationStatusName = (s) => CONVERSATION_STATUS[s] || '进行中'

export const LEVEL_NAMES = { 1: '普通', 2: '重要', 3: '紧急' }
export const levelName = (l) => LEVEL_NAMES[l] || '普通'

export const SOURCE_NAMES = { rag: '知识库检索', bailian: '百炼大模型', local: '本地知识库', rule: '规则应答' }
export const sourceName = (s) => SOURCE_NAMES[s] || s || ''

export const ORIGIN_NAMES = { dense: '向量', lexical: '关键词', rewrite: '改写', rerank: '重排' }
export const originName = (o) => ORIGIN_NAMES[o] || o || ''

export const HANDLE_RESULTS = [
  { value: 'CONTACTED', label: '已电话联系' },
  { value: 'PLAN_ADJUSTED', label: '已调整训练方案' },
  { value: 'REVISIT_BOOKED', label: '已预约复查' },
  { value: 'CLOSED', label: '无需处理/已结案' },
]
export const HANDLE_RESULT_NAMES = Object.fromEntries(HANDLE_RESULTS.map((r) => [r.value, r.label]))
export const handleResultName = (v) => HANDLE_RESULT_NAMES[v] || v || ''

export const FOLLOWUP_STATUS_NAMES = {
  1: '待随访',
  2: '随访中',
  3: '已随访',
  4: '流失预警',
  5: '已流失',
}

export function initials(name) {
  if (!name) return '·'
  const trimmed = String(name).trim()
  return /[\u4e00-\u9fa5]/.test(trimmed) ? trimmed.slice(-2) : trimmed.slice(0, 2).toUpperCase()
}

/* ---------- 业务字典 ---------- */

export const ALERT_TYPES = { 1: '流失预警', 2: '集中空档', 3: '异常指标', 4: '飞单嫌疑' }
export const alertTypeName = (t) => ALERT_TYPES[t] || '其他预警'

export const FOLLOWUP_TYPES = { 1: '微信', 2: '电话', 3: '现场', 4: '患者打卡' }
export const followupTypeName = (t) => FOLLOWUP_TYPES[t] || '其他'

export const SCALE_TYPES = { 1: '视力与屈光', 2: '训练依从性', 3: '用眼行为', 4: '生活质量', 5: '自定义' }
export const scaleTypeName = (t) => SCALE_TYPES[t] || '自定义'

export const BELONG_STATUS = { 1: '公司', 2: '医生', 3: '顾问' }
export const belongName = (s) => BELONG_STATUS[s] || '—'

export const SHIFT_TYPES = { 1: '早班', 2: '中班', 3: '晚班', 4: '全天' }
export const shiftName = (s) => SHIFT_TYPES[s] || '—'

export const GENDERS = { 1: '男', 2: '女' }
export const genderName = (g) => GENDERS[g] || '—'

export const ACCOUNT_STATUS = { 0: '已禁用', 1: '正常', 2: '已离职' }
export const accountStatusName = (s) => ACCOUNT_STATUS[s] || '正常'

export const FAQ_CATEGORY = { 1: '训练方案', 2: '用眼生活', 3: '心理与家庭', 4: '事务办理' }

/** 随访状态对应的徽标配色 */
export function followupStatusTone(status) {
  switch (Number(status)) {
    case 1:
      return 'badge-blue'
    case 2:
      return 'badge-teal'
    case 3:
      return 'badge-outline'
    case 4:
      return 'badge-amber'
    case 5:
      return 'badge-red'
    default:
      return 'badge-outline'
  }
}

export function levelTone(level) {
  if (Number(level) >= 3) return 'badge-red'
  if (Number(level) === 2) return 'badge-amber'
  return 'badge-outline'
}

/** 只保留 MM-DD，趋势图 X 轴用 */
export function monthDay(value) {
  if (!value) return ''
  const parts = String(value).split('-')
  return parts.length >= 3 ? `${parts[1]}-${parts[2]}` : String(value)
}

/* ------------------------------------------------------------------ 区域 */

/** 省级前两位（GB/T 2260） */
const PROVINCE_NAMES = {
  11: '北京', 12: '天津', 13: '河北', 14: '山西', 15: '内蒙古',
  21: '辽宁', 22: '吉林', 23: '黑龙江',
  31: '上海', 32: '江苏', 33: '浙江', 34: '安徽', 35: '福建', 36: '江西', 37: '山东',
  41: '河南', 42: '湖北', 43: '湖南', 44: '广东', 45: '广西', 46: '海南',
  50: '重庆', 51: '四川', 52: '贵州', 53: '云南', 54: '西藏',
  61: '陕西', 62: '甘肃', 63: '青海', 64: '宁夏', 65: '新疆',
}

const CITY_NAMES = {
  1101: '北京市辖区', 3101: '上海市辖区', 4401: '广州市', 4403: '深圳市',
}

const DISTRICT_NAMES = {
  110101: '东城区', 110102: '西城区', 110103: '朝阳区', 110108: '海淀区',
  310101: '黄浦区', 310104: '徐汇区', 310105: '长宁区', 310106: '静安区',
  440103: '荔湾区', 440104: '越秀区', 440105: '海珠区', 440305: '南山区',
}

/**
 * 区域编码转可读名称。
 * 编码按「长度即层级」解释：2 位省、4 位市、6 位区县。
 */
export function regionLabel(code) {
  if (!code) return '—'
  const s = String(code).trim()
  const province = PROVINCE_NAMES[s.slice(0, 2)]
  if (s.length === 2) return province || s
  if (s.length === 4) {
    const city = CITY_NAMES[s]
    return [province, city || `${s.slice(2)} 市辖区`].filter(Boolean).join(' ').trim() || s
  }
  if (s.length === 6) {
    const city = CITY_NAMES[s.slice(0, 4)]
    const district = DISTRICT_NAMES[s]
    return [province, city, district || s.slice(4)].filter(Boolean).join(' ') || s
  }
  return s
}
