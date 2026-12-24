<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from './AppIcon.vue'
import { canUseWorkbench, clearSession, displayName, hasWorkbench, isAdmin, isRegionManager, roleName, session } from '../stores/session'
import { connectRealtime, disconnectRealtime, onRealtime, rt } from '../stores/realtime'
import { alertApi, workbenchApi } from '../lib/api'
import { toast } from '../stores/toast'
import { initials, todayLabel } from '../lib/format'

const route = useRoute()
const router = useRouter()

const pending = ref(0)
const alertCount = ref(0)
let unsubscribe = null
let badgeTimer = null

const navItems = computed(() => {
  const items = []
  // 工作台与 AI 助手只给顾问/医生/管理员，区域经理没有待办可处理
  if (hasWorkbench.value) {
    items.push({ to: '/workbench', label: '工作台', icon: 'grid', badge: pending.value })
    items.push({ to: '/assistant', label: 'AI 助手', icon: 'chat' })
  }
  // 业务数据：区域经理可只读访问，他看到的范围由后端按区域收窄
  if (canUseWorkbench.value) {
    items.push({ to: '/patients', label: '患者档案', icon: 'users' })
    items.push({ to: '/followups', label: '随访记录', icon: 'clipboard' })
    items.push({ to: '/alerts', label: '预警中心', icon: 'bell', badge: alertCount.value })
  }
  if (hasWorkbench.value) {
    items.push({ to: '/research', label: '科研数据', icon: 'arrowDown' })
  }
  if (isAdmin.value) {
    items.push({ separator: 'admin' })
    items.push({ to: '/dashboard', label: '数据看板', icon: 'chart' })
    items.push({ to: '/admin', label: '系统管理', icon: 'settings' })
  } else if (isRegionManager.value) {
    items.push({ separator: 'admin' })
    items.push({ to: '/dashboard', label: '区域看板', icon: 'chart' })
  }
  return items
})

const statusMeta = computed(() => {
  switch (rt.status) {
    case 'connected':
      return { text: '实时在线', tone: 'ok' }
    case 'connecting':
      return { text: '连接中', tone: 'wait' }
    case 'reconnecting':
      return { text: '重连中', tone: 'wait' }
    case 'offline':
      return { text: '连接断开', tone: 'bad' }
    default:
      return { text: '未连接', tone: 'idle' }
  }
})

async function loadBadge() {
  // 区域经理没有工作台权限，预警数单独取
  if (isRegionManager.value) {
    try {
      alertCount.value = Number((await alertApi.unhandledCount()) || 0)
    } catch {
      /* 静默 */
    }
    return
  }
  if (!hasWorkbench.value) return
  try {
    const data = await workbenchApi.summary()
    alertCount.value = Number(data?.alertUnhandled || 0)
    pending.value = alertCount.value + Number(data?.aiTransferPending || 0)
  } catch {
    /* 徽标失败不影响主流程，静默 */
  }
}

function scheduleBadgeRefresh() {
  clearTimeout(badgeTimer)
  badgeTimer = setTimeout(loadBadge, 400)
}

function handleEvent(event, data) {
  if (event === 'alert') {
    const crisis = Number(data?.level) >= 3
    toast(data?.title || '收到一条新预警', crisis ? 'error' : 'warning', {
      title: crisis ? '紧急预警' : data?.alertTypeName || '新预警',
      duration: crisis ? 8000 : 5000,
    })
  } else if (event === 'ai_transfer') {
    const crisis = Boolean(data?.crisis)
    toast(data?.title || '有会话转人工', crisis ? 'error' : 'warning', {
      title: crisis ? '风险转人工' : 'AI 转人工',
      duration: crisis ? 8000 : 5000,
    })
  }
  if (data?.refreshTodo || event === 'alert' || event === 'ai_transfer') {
    scheduleBadgeRefresh()
  }
}

function logout() {
  disconnectRealtime()
  clearSession()
  router.replace('/login')
}

onMounted(() => {
  loadBadge()
  if (hasWorkbench.value && session.token) {
    connectRealtime(session.token)
    unsubscribe = onRealtime(handleEvent)
  }
})

onBeforeUnmount(() => {
  unsubscribe?.()
  clearTimeout(badgeTimer)
})
</script>

<template>
  <div class="shell">
    <aside class="rail">
      <div class="brand">
        <span class="brand-mark">
          <AppIcon name="leaf" :size="20" :stroke-width="1.9" />
        </span>
        <span class="brand-text">
          <span class="brand-name">心屿</span>
          <span class="brand-sub">康复随访</span>
        </span>
      </div>

      <nav class="nav">
        <template v-for="item in navItems" :key="item.to || item.separator">
          <span v-if="item.separator" class="nav-sep" />
          <RouterLink v-else :to="item.to" class="nav-item" active-class="is-active">
            <AppIcon :name="item.icon" :size="18" />
            <span class="nav-label">{{ item.label }}</span>
            <span v-if="item.badge" class="nav-badge">{{ item.badge > 99 ? '99+' : item.badge }}</span>
          </RouterLink>
        </template>
      </nav>

      <div class="rail-spacer" />

      <div v-if="canUseWorkbench" class="conn-card" :class="`is-${statusMeta.tone}`">
        <span class="conn-dot" />
        <div class="conn-body">
          <span class="conn-text">{{ statusMeta.text }}</span>
          <span class="conn-sub">
            {{ rt.onlineUsers != null ? `${rt.onlineUsers} 位同事在线` : '工作台实时推送' }}
          </span>
        </div>
      </div>

      <div class="rail-user">
        <span class="avatar">{{ initials(displayName()) }}</span>
        <div class="user-meta">
          <span class="user-name">{{ displayName() }}</span>
          <span class="user-role">{{ roleName(session.user?.role) }}</span>
        </div>
        <button class="icon-btn" title="退出登录" @click="logout">
          <AppIcon name="logout" :size="16" />
        </button>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar-title">
          <h1>{{ route.meta.title }}</h1>
          <p>{{ route.meta.subtitle }}</p>
        </div>
        <div class="topbar-right">
          <span v-if="canUseWorkbench" class="status-pill" :class="`is-${statusMeta.tone}`">
            <AppIcon :name="rt.status === 'connected' ? 'wifi' : 'wifiOff'" :size="13" />
            {{ statusMeta.text }}
          </span>
          <span class="today">{{ todayLabel() }}</span>
        </div>
      </header>

      <main class="content">
        <RouterView v-slot="{ Component }">
          <Transition name="view" mode="out-in">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>

<style scoped>
.shell {
  display: grid;
  grid-template-columns: 232px minmax(0, 1fr);
  min-height: 100vh;
}

/* ---------------- 左侧栏 ---------------- */
.rail {
  position: sticky;
  top: 0;
  height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 22px;
  padding: 22px 14px 16px;
  background: var(--surface);
  border-right: 1px solid var(--line);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 8px;
}
.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  background: linear-gradient(150deg, #178a80, #0b5f58);
  color: #fff;
  box-shadow: 0 6px 14px -8px rgba(15, 118, 110, 0.9);
}
.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}
.brand-name {
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0.04em;
}
.brand-sub {
  font-size: 10.5px;
  color: var(--muted-2);
  letter-spacing: 0.14em;
}

.nav {
  display: flex;
  flex-direction: column;
  gap: 3px;
  overflow-y: auto;
  scrollbar-width: none;
}
.nav::-webkit-scrollbar {
  display: none;
}
.nav-sep {
  height: 1px;
  margin: 7px 10px;
  background: var(--line-soft);
}
.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 10px;
  border-radius: 10px;
  color: var(--ink-2);
  font-size: 13.5px;
  font-weight: 500;
  transition: background 0.15s ease, color 0.15s ease;
}
.nav-item:hover {
  background: var(--surface-2);
  color: var(--ink);
}
.nav-item.is-active {
  background: var(--primary-soft);
  color: var(--primary-ink);
}
.nav-label {
  flex: 1;
}
.nav-badge {
  min-width: 19px;
  height: 19px;
  padding: 0 5px;
  border-radius: 99px;
  background: var(--crisis);
  color: #fff;
  font-size: 10.5px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.rail-spacer {
  flex: 1;
}

.conn-card {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 11px;
  border-radius: 10px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
}
.conn-dot {
  width: 7px;
  height: 7px;
  border-radius: 99px;
  margin-top: 6px;
  flex: none;
  background: var(--muted-2);
}
.is-ok .conn-dot {
  background: #17a673;
  box-shadow: 0 0 0 3px rgba(23, 166, 115, 0.15);
}
.is-wait .conn-dot {
  background: var(--warn);
  animation: pulse 1.4s ease infinite;
}
.is-bad .conn-dot {
  background: var(--crisis);
}
@keyframes pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}
.conn-body {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
  min-width: 0;
}
.conn-text {
  font-size: 12px;
  font-weight: 500;
  color: var(--ink-2);
}
.conn-sub {
  font-size: 11px;
  color: var(--muted-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rail-user {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 9px 8px 0;
  border-top: 1px solid var(--line-soft);
  margin-top: 4px;
}
.avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: var(--primary-soft);
  color: var(--primary-ink);
  font-size: 11.5px;
  font-weight: 600;
  flex: none;
}
.user-meta {
  flex: 1;
  display: flex;
  flex-direction: column;
  line-height: 1.3;
  min-width: 0;
}
.user-name {
  font-size: 12.5px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.user-role {
  font-size: 11px;
  color: var(--muted-2);
}

/* ---------------- 主区域 ---------------- */
.main {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 66px;
  padding: 0 28px;
  background: rgba(245, 244, 240, 0.82);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid var(--line-soft);
}
.topbar-title h1 {
  font-family: var(--font-display);
  font-size: 19px;
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.3;
}
.topbar-title p {
  font-size: 11.5px;
  color: var(--muted-2);
  letter-spacing: 0.02em;
}
.topbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
}
.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 10px;
  border-radius: 99px;
  font-size: 11.5px;
  font-weight: 500;
  background: var(--surface-2);
  border: 1px solid var(--line);
  color: var(--muted);
}
.status-pill.is-ok {
  color: #0f7a5c;
  background: #eaf6f1;
  border-color: #d2ebe1;
}
.status-pill.is-wait {
  color: var(--warn);
  background: var(--warn-soft);
  border-color: var(--warn-line);
}
.status-pill.is-bad {
  color: var(--crisis);
  background: var(--crisis-soft);
  border-color: var(--crisis-line);
}
.today {
  font-size: 12px;
  color: var(--muted);
  padding-left: 12px;
  border-left: 1px solid var(--line);
}

.content {
  flex: 1;
  min-width: 0;
  padding: 22px 28px 56px;
  max-width: 1360px;
  width: 100%;
}

.view-enter-active,
.view-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}
.view-enter-from {
  opacity: 0;
  transform: translateY(4px);
}
.view-leave-to {
  opacity: 0;
}

/* ---------------- 响应式 ---------------- */
@media (max-width: 900px) {
  .shell {
    grid-template-columns: 1fr;
    /* 默认 align-content: stretch 会把空余高度摊到两行上，栏下面留一大片空白 */
    align-content: start;
  }
  .rail {
    position: sticky;
    top: 0;
    z-index: 30;
    height: auto;
    flex-direction: row;
    align-items: center;
    gap: 8px;
    padding: 9px 12px;
    border-right: 0;
    border-bottom: 1px solid var(--line);
  }
  .brand,
  .rail-spacer,
  .conn-card,
  .user-meta {
    display: none;
  }
  .nav {
    flex: 1;
    flex-direction: row;
    gap: 2px;
    min-width: 0;
    overflow-x: auto;
    overflow-y: visible;
    scrollbar-width: none;
    -webkit-overflow-scrolling: touch;
  }
  .nav::-webkit-scrollbar {
    display: none;
  }
  .nav-sep {
    display: none;
  }
  .nav-item {
    height: 34px;
    padding: 0 9px;
    gap: 6px;
    font-size: 12.5px;
    white-space: nowrap;
    flex-shrink: 0;
  }
  .nav-label {
    white-space: nowrap;
  }
  .nav-badge {
    min-width: 17px;
    height: 17px;
    font-size: 10px;
  }
  .rail-user {
    border-top: 0;
    margin: 0;
    padding: 0;
    gap: 4px;
  }
  .topbar {
    display: none;
  }
  .content {
    padding: 16px 14px 48px;
  }
}

@media (max-width: 620px) {
  /* 图标够了：七个入口在 390px 屏幕上塞不下文字 */
  .nav-label {
    display: none;
  }
  .nav-item {
    padding: 0 10px;
    position: relative;
  }
  .nav-badge {
    position: absolute;
    top: 2px;
    right: 2px;
    min-width: 15px;
    height: 15px;
    padding: 0 4px;
    font-size: 9.5px;
  }
}
</style>
