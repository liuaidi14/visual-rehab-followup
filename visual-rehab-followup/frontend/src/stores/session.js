import { reactive, computed } from 'vue'

const TOKEN_KEY = 'rehab.token'
const USER_KEY = 'rehab.user'

function readUser() {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export const session = reactive({
  token: localStorage.getItem(TOKEN_KEY) || '',
  user: readUser(),
})

export const isLoggedIn = computed(() => Boolean(session.token))

export const ROLE_NAMES = { 1: '患者', 2: '随访顾问', 3: '医生', 4: '管理员', 5: '区域经理' }

export const roleName = (role) => ROLE_NAMES[role] || '未知角色'

/** 员工端（患者/随访/预警/看板这类业务页面）对顾问、医生、管理员、区域经理开放 */
export const canUseWorkbench = computed(() => [2, 3, 4, 5].includes(Number(session.user?.role)))

/** 工作台本身只给顾问 / 医生 / 管理员，区域经理没有待办，后端 @RequireRole({2,3,4}) 也拦着 */
export const hasWorkbench = computed(() => [2, 3, 4].includes(Number(session.user?.role)))

/** 区域经理：只读本区域业务数据 */
export const isRegionManager = computed(() => Number(session.user?.role) === 5)

/**
 * 业务写权限（建患者、改患者、登记随访、处理预警等）。
 * 区域经理是纯只读视角，后端对应接口 @RequireRole({2,3,4}) 会直接 403，
 * 所以前端凡是新增/编辑/处理的入口都要用它收起，避免点了必然失败。
 */
export const canEditBusiness = computed(() => [2, 3, 4].includes(Number(session.user?.role)))

/** 系统管理（账号/医院/FAQ/审计）只给管理员 */
export const isAdmin = computed(() => Number(session.user?.role) === 4)

/** 患者（role=1）走手机端 /m，员工走 /workbench */
export const isPatient = computed(() => Number(session.user?.role) === 1)

export function saveLogin(data) {
  session.token = data.token
  session.user = {
    userId: data.userId,
    username: data.username,
    realName: data.realName,
    phone: data.phone,
    role: data.role,
    regionCode: data.regionCode,
    hospitalId: data.hospitalId,
    departmentId: data.departmentId,
  }
  localStorage.setItem(TOKEN_KEY, data.token)
  localStorage.setItem(USER_KEY, JSON.stringify(session.user))
}

export function clearSession() {
  session.token = ''
  session.user = null
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}

/** 展示名：有姓名用姓名，没有就用账号，避免页面出现 "null" */
export function displayName(user = session.user) {
  return user?.realName || user?.username || '未登录'
}
