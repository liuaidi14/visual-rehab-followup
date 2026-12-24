import { createRouter, createWebHistory } from 'vue-router'
import { session, canUseWorkbench, hasWorkbench, isAdmin, isPatient, isRegionManager } from './stores/session'
import AppShell from './components/AppShell.vue'

/** 登录后 / 被拦时该回哪：患者去手机端，区域经理去区域看板，其余员工去工作台 */
const homeFor = () => {
  if (isPatient.value) return '/m/home'
  if (isRegionManager.value) return '/dashboard'
  return '/workbench'
}

const routes = [
  // ---------------------------------------------------------------- 患者端
  {
    path: '/m',
    component: () => import('./views/patient/PatientLayout.vue'),
    meta: { patientOnly: true },
    children: [
      { path: '', redirect: '/m/home' },
      {
        path: 'home',
        name: 'patient-home',
        component: () => import('./views/patient/PatientHome.vue'),
        meta: { title: '我的康复' },
      },
      {
        path: 'records',
        name: 'patient-records',
        component: () => import('./views/patient/PatientRecords.vue'),
        meta: { title: '我的记录' },
      },
      {
        path: 'scales',
        name: 'patient-scales',
        component: () => import('./views/patient/PatientScales.vue'),
        meta: { title: '自评量表' },
      },
      {
        path: 'me',
        name: 'patient-me',
        component: () => import('./views/patient/PatientMe.vue'),
        meta: { title: '我的' },
      },
    ],
  },

  // ---------------------------------------------------------------- 员工端
  {
    path: '/',
    component: AppShell,
    children: [
      { path: '', redirect: () => homeFor() },
      {
        path: 'workbench',
        name: 'workbench',
        component: () => import('./views/WorkbenchView.vue'),
        meta: { title: '工作台', subtitle: '待办聚合 · 实时推送', requiresWorkbench: true, requiresStaff: true },
      },
      {
        path: 'assistant',
        name: 'assistant',
        component: () => import('./views/AssistantView.vue'),
        meta: { title: 'AI 助手', subtitle: '多轮对话 · 风险识别 · 转人工', requiresStaff: true },
      },
      {
        path: 'patients',
        name: 'patients',
        component: () => import('./views/PatientsView.vue'),
        meta: { title: '患者档案', subtitle: '档案 · 随访 · 病历 · 量表', requiresWorkbench: true },
      },
      {
        path: 'followups',
        name: 'followups',
        component: () => import('./views/FollowupsView.vue'),
        meta: { title: '随访记录', subtitle: '登记 · 筛选 · 追溯', requiresWorkbench: true },
      },
      {
        path: 'alerts',
        name: 'alerts',
        component: () => import('./views/AlertsView.vue'),
        meta: { title: '预警中心', subtitle: '流失 · 空档 · 异常指标', requiresWorkbench: true },
      },
      {
        path: 'research',
        name: 'research',
        component: () => import('./views/ResearchView.vue'),
        meta: { title: '科研数据', subtitle: '申请 · 审批 · 匿名导出', requiresWorkbench: true, requiresStaff: true },
      },
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('./views/DashboardView.vue'),
        meta: { title: '数据看板', subtitle: '趋势 · 分布 · 机构对比', requiresDashboard: true },
      },
      {
        path: 'admin',
        name: 'admin',
        component: () => import('./views/AdminView.vue'),
        meta: { title: '系统管理', subtitle: '账号 · 知识库 · 医院', requiresAdmin: true },
      },
    ],
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('./views/LoginView.vue'),
    meta: { public: true },
  },
  { path: '/:pathMatch(.*)*', redirect: () => homeFor() },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach((to) => {
  if (to.meta.public) {
    // 已登录还去登录页，送回各自的主页
    if (session.token) return homeFor()
    return true
  }
  if (!session.token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 患者端只给患者；员工误入时回工作台
  if (to.matched.some((r) => r.meta.patientOnly) && !isPatient.value) {
    return '/workbench'
  }
  // 员工端页面不给患者，患者一律回手机端
  if (to.meta.requiresWorkbench && !canUseWorkbench.value) {
    return '/m/home'
  }
  // 工作台 / AI 助手 / 科研导出只给顾问、医生、管理员；区域经理回看板
  if (to.meta.requiresStaff && !hasWorkbench.value) {
    return isRegionManager.value ? '/dashboard' : '/m/home'
  }
  // 看板：管理员看全量，区域经理看本区域
  if (to.meta.requiresDashboard && !isAdmin.value && !isRegionManager.value) {
    return '/m/home'
  }
  // 系统管理只给管理员
  if (to.meta.requiresAdmin && !isAdmin.value) {
    return homeFor()
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title ? `${to.meta.title} · 明视` : '明视 · 视觉康复随访'
  document.title = title
})

export default router
