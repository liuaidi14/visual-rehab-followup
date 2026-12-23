<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import FollowupDialog from '../components/FollowupDialog.vue'
import RemarkDialog from '../components/RemarkDialog.vue'
import TranscriptDrawer from '../components/TranscriptDrawer.vue'
import { alertApi, workbenchApi } from '../lib/api'
import { displayName, session } from '../stores/session'
import { onRealtime, rt } from '../stores/realtime'
import { toast } from '../stores/toast'
import { greeting, levelName, timeAgo, todayLabel } from '../lib/format'

const summary = ref(null)
const todo = ref(null)
const filter = ref('ALL')
const loading = ref(true)
const refreshing = ref(false)
const loadError = ref('')
const updatedAt = ref(null)
const liveFlash = ref(false)

const alertTarget = ref(null)
const followupTarget = ref(null)
const transcriptId = ref(null)
const transcriptOpen = ref(false)
const dialogBusy = ref(false)

let unsubscribe = null
let unsubscribeOnline = null
let refreshTimer = null
let flashTimer = null
let onlineTimer = null

const counts = computed(() => todo.value?.counts || {})
const items = computed(() => todo.value?.items || [])

/** 后端返回的 total 是全量待办数，筛选后要按分类算，否则标题数字会和列表对不上 */
const allCount = computed(
  () =>
    Number(counts.value.alertUnhandled || 0) +
    Number(counts.value.aiTransferPending || 0) +
    Number(counts.value.followupOverdue || 0) +
    Number(counts.value.followupToday || 0)
)

const visibleTotal = computed(() => {
  if (filter.value === 'ALERT') return Number(counts.value.alertUnhandled || 0)
  if (filter.value === 'AI_TRANSFER') return Number(counts.value.aiTransferPending || 0)
  if (filter.value === 'FOLLOWUP') {
    return Number(counts.value.followupOverdue || 0) + Number(counts.value.followupToday || 0)
  }
  return allCount.value
})

const urgentCount = computed(() => items.value.filter((i) => Number(i.level) >= 3).length)

const filters = computed(() => [
  { key: 'ALL', label: '全部', count: allCount.value },
  { key: 'ALERT', label: '异常预警', count: Number(counts.value.alertUnhandled || 0) },
  { key: 'AI_TRANSFER', label: 'AI 转人工', count: Number(counts.value.aiTransferPending || 0) },
  {
    key: 'FOLLOWUP',
    label: '随访计划',
    count: Number(counts.value.followupOverdue || 0) + Number(counts.value.followupToday || 0),
  },
])

const stats = computed(() => {
  const s = summary.value || {}
  const c = counts.value
  return [
    {
      key: 'patientCount',
      label: '在管患者',
      value: s.patientCount,
      icon: 'users',
      hint: `${c.lostRisk || 0} 人流失预警`,
      tone: 'plain',
    },
    {
      key: 'followed',
      label: '本月已随访',
      value: s.followedThisMonth,
      icon: 'checkCircle',
      hint: '按随访记录统计',
      tone: 'plain',
    },
    {
      key: 'pending',
      label: '待随访',
      value: s.pendingFollowup,
      icon: 'calendar',
      hint: `${c.followupOverdue || 0} 人已逾期`,
      tone: 'plain',
    },
    {
      key: 'alert',
      label: '未处理预警',
      value: s.alertUnhandled,
      icon: 'alert',
      hint: '点击查看待办',
      tone: Number(s.alertUnhandled) > 0 ? 'danger' : 'plain',
      goFilter: 'ALERT',
    },
    {
      key: 'transfer',
      label: 'AI 转人工待跟进',
      value: s.aiTransferPending,
      icon: 'chat',
      hint: '风险会话优先',
      tone: Number(s.aiTransferPending) > 0 ? 'amber' : 'plain',
      goFilter: 'AI_TRANSFER',
    },
    {
      key: 'aiChat',
      label: '今日 AI 对话',
      value: s.aiChatToday,
      icon: 'sparkles',
      hint: '名下患者',
      tone: 'plain',
    },
  ]
})

const statusText = computed(() => {
  switch (rt.status) {
    case 'connected':
      return '已连接'
    case 'connecting':
      return '连接中'
    case 'reconnecting':
      return `重连中（第 ${rt.attempts} 次）`
    case 'offline':
      return '已断开'
    default:
      return '未连接'
  }
})

const eventLabel = { alert: '预警', ai_transfer: '转人工', todo_refresh: '刷新' }

function eventTitle(event) {
  const data = event.data || {}
  if (event.event === 'alert') return data.title || data.alertTypeName || '新的预警'
  if (event.event === 'ai_transfer') return data.title || '有会话申请转人工'
  return data.reason || '待办数据有变动'
}

async function loadSummary() {
  try {
    summary.value = await workbenchApi.summary()
  } catch (e) {
    loadError.value = e.message || '概览加载失败'
  }
}

async function loadTodo({ silent = false } = {}) {
  if (!silent) refreshing.value = true
  try {
    const params = filter.value === 'ALL' ? undefined : filter.value
    todo.value = await workbenchApi.todo(params)
    updatedAt.value = new Date()
    loadError.value = ''
  } catch (e) {
    loadError.value = e.message || '待办加载失败'
  } finally {
    refreshing.value = false
    loading.value = false
  }
}

async function refreshAll(silent = false) {
  await Promise.allSettled([loadSummary(), loadTodo({ silent })])
}

/** 在线人数不在推送里，单独查一次，页面停留期间定时刷新 */
async function loadOnline() {
  try {
    const data = await workbenchApi.wsOnline()
    rt.onlineUsers = data?.onlineUsers ?? null
    rt.onlineSessions = data?.onlineSessions ?? null
  } catch {
    /* 统计失败不影响待办 */
  }
}

function setFilter(key) {
  if (filter.value === key) return
  filter.value = key
  loadTodo()
}

function scheduleRefresh() {
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => {
    refreshAll(true)
    liveFlash.value = true
    clearTimeout(flashTimer)
    flashTimer = setTimeout(() => (liveFlash.value = false), 3600)
  }, 450)
}

function onEvent(event) {
  if (['alert', 'ai_transfer', 'todo_refresh'].includes(event)) scheduleRefresh()
}

function primaryAction(item) {
  if (item.type === 'ALERT') alertTarget.value = item
  else if (item.type === 'AI_TRANSFER') openTranscript(item)
  else if (item.type === 'FOLLOWUP') followupTarget.value = { id: item.patientId, realName: item.patientName }
}

function actionLabel(item) {
  if (item.type === 'ALERT') return '处理预警'
  if (item.type === 'AI_TRANSFER') return '查看对话'
  return '登记随访'
}

function openTranscript(item) {
  transcriptId.value = item.bizId
  transcriptOpen.value = true
}

async function submitAlert(remark) {
  if (!alertTarget.value) return
  dialogBusy.value = true
  try {
    await alertApi.handle(alertTarget.value.bizId, remark || '工作台快速处理')
    toast.success('预警已处理')
    alertTarget.value = null
    await refreshAll(true)
  } catch (e) {
    toast.error(e.message || '处理失败')
  } finally {
    dialogBusy.value = false
  }
}

const levelClass = (level) => (Number(level) >= 3 ? 'is-urgent' : Number(level) === 2 ? 'is-warn' : 'is-normal')

const typeClass = (type) =>
  type === 'ALERT' ? 'badge-red' : type === 'AI_TRANSFER' ? 'badge-blue' : 'badge-amber'

const updatedLabel = computed(() => {
  if (!updatedAt.value) return ''
  const d = updatedAt.value
  const pad = (n) => String(n).padStart(2, '0')
  return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
})

onMounted(() => {
  // 先订阅再拉数据：AppShell 的 WebSocket 可能比接口先连上，
  // 如果等 await 完再订阅，会漏掉 connected 事件，在线人数就停在 0
  unsubscribe = onRealtime(onEvent)
  unsubscribeOnline = onRealtime((type) => {
    if (type === 'connected' || type === 'status') setTimeout(loadOnline, 150)
  })
  onlineTimer = setInterval(loadOnline, 60_000)

  refreshAll()
  loadOnline()
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribeOnline?.()
  clearTimeout(refreshTimer)
  clearTimeout(flashTimer)
  clearInterval(onlineTimer)
})
</script>

<template>
  <div class="workbench">
    <section class="hero">
      <div class="hero-text">
        <h2>{{ greeting() }}，{{ displayName() }}</h2>
        <p>
          {{ todayLabel() }}
          <span class="sep">·</span>
          <template v-if="allCount">
            共 {{ allCount }} 条待办<template v-if="urgentCount && filter === 'ALL'">
              ，其中 <strong>{{ urgentCount }} 条紧急</strong></template
            >
          </template>
          <template v-else>今天没有待办，保持关注即可</template>
        </p>
      </div>
      <div class="hero-actions">
        <Transition name="fade">
          <span v-if="liveFlash" class="live-flash">
            <span class="dot" />
            收到新推送，已自动刷新
          </span>
        </Transition>
        <span v-if="updatedLabel" class="updated">更新于 {{ updatedLabel }}</span>
        <button class="btn btn-ghost btn-sm" :disabled="refreshing" @click="refreshAll()">
          <AppIcon name="refresh" :size="14" :class="{ spin: refreshing }" />
          刷新
        </button>
      </div>
    </section>

    <p v-if="loadError" class="alert-bar">
      <AppIcon name="alert" :size="15" />
      {{ loadError }}
      <button class="btn-quiet alert-retry" @click="refreshAll()">重试</button>
    </p>

    <section class="stats">
      <button
        v-for="stat in stats"
        :key="stat.key"
        class="stat-card"
        :class="[`tone-${stat.tone}`, { 'is-static': !stat.goFilter }]"
        :disabled="!stat.goFilter"
        @click="stat.goFilter && setFilter(stat.goFilter)"
      >
        <div class="stat-top">
          <span class="stat-label">{{ stat.label }}</span>
          <span class="stat-icon"><AppIcon :name="stat.icon" :size="15" /></span>
        </div>
        <div class="stat-value">
          <span v-if="stat.value == null" class="skeleton sk-num" />
          <template v-else>{{ stat.value }}</template>
        </div>
        <div class="stat-hint">{{ stat.hint }}</div>
      </button>
    </section>

    <div class="columns">
      <section class="panel">
        <header class="panel-head">
          <div class="panel-title">
            待办事项
            <span class="panel-count">{{ visibleTotal }}</span>
          </div>
          <div class="chips">
            <button
              v-for="f in filters"
              :key="f.key"
              class="chip"
              :class="{ 'is-on': filter === f.key }"
              @click="setFilter(f.key)"
            >
              {{ f.label }}
              <span class="chip-count">{{ f.count }}</span>
            </button>
          </div>
        </header>

        <div class="panel-body" :class="{ 'is-refreshing': refreshing && !loading }">
          <div v-if="loading" class="todo-skeletons">
            <div v-for="n in 4" :key="n" class="sk-card">
              <div class="skeleton" style="width: 32%; height: 12px" />
              <div class="skeleton" style="width: 70%; height: 15px" />
              <div class="skeleton" style="width: 92%; height: 12px" />
            </div>
          </div>

          <div v-else-if="!items.length" class="empty">
            <span class="empty-mark">
              <AppIcon :name="filter === 'ALL' ? 'checkCircle' : 'inbox'" :size="20" />
            </span>
            <span class="empty-title">{{ filter === 'ALL' ? '待办已清空' : '这个分类下暂无待办' }}</span>
            <span class="empty-desc">
              {{ filter === 'ALL' ? '新的预警或转人工会话会实时出现在这里' : '切换其他分类看看' }}
            </span>
          </div>

          <TransitionGroup v-else name="list" tag="div" class="todo-list">
            <article v-for="item in items" :key="`${item.type}-${item.bizId}`" class="todo" :class="levelClass(item.level)">
              <span class="todo-bar" />
              <div class="todo-main">
                <div class="todo-top">
                  <span class="badge" :class="typeClass(item.type)">{{ item.typeName }}</span>
                  <span v-if="Number(item.level) >= 2" class="badge badge-outline level">
                    {{ levelName(item.level) }}
                  </span>
                  <span class="todo-time">{{ timeAgo(item.bizTime) }}</span>
                </div>

                <h3 class="todo-title">{{ item.title }}</h3>
                <p v-if="item.content" class="todo-content">{{ item.content }}</p>

                <div class="todo-foot">
                  <span class="patient">
                    <AppIcon name="users" :size="13" />
                    {{ item.patientName || '未关联患者' }}
                  </span>
                  <div class="todo-actions">
                    <button class="btn btn-primary btn-sm" @click="primaryAction(item)">
                      {{ actionLabel(item) }}
                      <AppIcon name="arrowRight" :size="13" />
                    </button>
                  </div>
                </div>
              </div>
            </article>
          </TransitionGroup>
        </div>

        <footer v-if="items.length" class="panel-foot">
          最多展示最近 30 条，按紧急程度与时间排序
        </footer>
      </section>

      <aside class="side">
        <div class="card side-card">
          <header class="side-head">
            <span class="side-title">实时推送</span>
            <span class="conn-pill" :class="`tone-${rt.status}`">
              <span class="conn-dot" />
              {{ statusText }}
            </span>
          </header>

          <div class="conn-meta">
            <div class="meta-row">
              <span>在线人数</span>
              <strong>{{ rt.onlineUsers ?? '—' }}</strong>
            </div>
            <div class="meta-row">
              <span>连接数</span>
              <strong>{{ rt.onlineSessions ?? '—' }}</strong>
            </div>
            <div class="meta-row">
              <span>当前账号</span>
              <strong>#{{ session.user?.userId }}</strong>
            </div>
          </div>

          <div class="feed">
            <div v-if="!rt.events.length" class="feed-empty">
              暂无推送事件，产生预警或转人工时会实时出现在这里
            </div>
            <div v-for="event in rt.events" :key="event.id" class="feed-item">
              <span class="feed-dot" :class="`ev-${event.event}`" />
              <div class="feed-body">
                <div class="feed-title">{{ eventTitle(event) }}</div>
                <div class="feed-meta">
                  {{ eventLabel[event.event] || event.event }} · {{ timeAgo(event.at) }}
                </div>
              </div>
            </div>
          </div>

          <p class="side-note">
            推送只携带事件，前端收到后重新拉取待办，避免前后端各算一套聚合口径。
          </p>
        </div>

        <div class="card side-card crisis-card">
          <header class="side-head">
            <span class="side-title">
              <AppIcon name="shieldAlert" :size="15" />
              眼部急症处置三步
            </span>
          </header>
          <ol class="steps">
            <li><strong>30 分钟内电话核实</strong>确认单眼还是双眼、有无外伤、多久前发生</li>
            <li><strong>判断是否急诊</strong>突然视力下降、眼外伤、化学伤、术后异常一律指引就近眼科急诊</li>
            <li><strong>记录并上报</strong>在处理预警时写明处置经过，急症事件同步区域负责人</li>
          </ol>
          <a class="hotline" href="tel:120">
            <AppIcon name="phone" :size="14" />
            急救电话 120
          </a>
        </div>
      </aside>
    </div>

    <RemarkDialog
      :open="Boolean(alertTarget)"
      title="处理预警"
      :desc="alertTarget ? `${alertTarget.typeName} · ${alertTarget.patientName || '未关联患者'}` : ''"
      label="处置说明"
      placeholder="例如：已电话联系家长，指导按时遮盖，已预约明日门诊"
      confirm-text="确认已处理"
      :loading="dialogBusy"
      @close="alertTarget = null"
      @confirm="submitAlert"
    />

    <FollowupDialog
      :open="Boolean(followupTarget)"
      :patient="followupTarget"
      @close="followupTarget = null"
      @saved="refreshAll(true)"
    />

    <TranscriptDrawer
      :open="transcriptOpen"
      :conversation-id="transcriptId"
      @close="transcriptOpen = false"
      @handled="refreshAll(true)"
    />
  </div>
</template>

<style scoped>
.workbench {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1240px;
}

/* ---------- 顶部问候 ---------- */
.hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.hero-text h2 {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.35;
}
.hero-text p {
  margin-top: 5px;
  font-size: 12.5px;
  color: var(--muted);
}
.hero-text strong {
  color: var(--crisis);
  font-weight: 600;
}
.sep {
  margin: 0 5px;
  color: var(--muted-2);
}
.hero-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.updated {
  font-size: 11.5px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}
.live-flash {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  color: var(--primary-ink);
  background: var(--primary-soft);
  border-radius: 99px;
  padding: 4px 10px;
}
.live-flash .dot {
  background: var(--primary);
}

.alert-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 12px;
  border-radius: 10px;
  background: var(--crisis-soft);
  border: 1px solid var(--crisis-line);
  color: var(--crisis);
  font-size: 12.5px;
}
.alert-retry {
  margin-left: auto;
  color: var(--crisis);
  height: 26px;
}

/* ---------- 数字卡 ---------- */
.stats {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
}
.stat-card {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 13px 14px 12px;
  text-align: left;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 13px;
  box-shadow: var(--shadow-xs);
  transition: border-color 0.16s ease, box-shadow 0.16s ease, transform 0.16s ease;
}
.stat-card:not(.is-static):hover {
  border-color: var(--primary-soft-2);
  box-shadow: var(--shadow-sm);
  transform: translateY(-1px);
}
.stat-card.is-static {
  cursor: default;
}
.stat-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.stat-label {
  font-size: 11.5px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.stat-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 7px;
  background: var(--surface-3);
  color: var(--muted);
  flex: none;
}
.stat-value {
  font-family: var(--font-display);
  font-size: 27px;
  font-weight: 600;
  line-height: 1.25;
  letter-spacing: 0.01em;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
  min-height: 34px;
  display: flex;
  align-items: center;
}
.sk-num {
  width: 40px;
  height: 22px;
}
.stat-hint {
  font-size: 10.5px;
  color: var(--muted-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.tone-danger .stat-value {
  color: var(--crisis);
}
.tone-danger .stat-icon {
  background: var(--crisis-soft);
  color: var(--crisis);
}
.tone-amber .stat-value {
  color: var(--warn);
}
.tone-amber .stat-icon {
  background: var(--warn-soft);
  color: var(--warn);
}
.tone-danger {
  border-color: var(--crisis-line);
}

/* ---------- 双栏 ---------- */
.columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 318px;
  gap: 14px;
  align-items: start;
}

.panel {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  overflow: hidden;
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 14px 16px;
  border-bottom: 1px solid var(--line-soft);
}
.panel-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.01em;
}
.panel-count {
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: 99px;
  background: var(--surface-3);
  color: var(--muted);
  font-size: 11px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.chips {
  display: flex;
  gap: 4px;
  padding: 3px;
  background: var(--surface-3);
  border-radius: 9px;
  max-width: 100%;
  overflow-x: auto;
  scrollbar-width: none;
}
.chips::-webkit-scrollbar {
  display: none;
}
.chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 27px;
  padding: 0 9px;
  border-radius: 7px;
  font-size: 12px;
  color: var(--muted);
  transition: all 0.15s ease;
}
.chip:hover {
  color: var(--ink);
}
.chip.is-on {
  background: var(--surface);
  color: var(--ink);
  font-weight: 500;
  box-shadow: var(--shadow-xs);
}
.chip-count {
  font-size: 10.5px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}
.chip.is-on .chip-count {
  color: var(--primary);
}

.panel-body {
  padding: 10px;
  transition: opacity 0.15s ease;
}
.panel-body.is-refreshing {
  opacity: 0.65;
}

.todo-skeletons {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 4px;
}
.sk-card {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 14px;
  border: 1px solid var(--line-soft);
  border-radius: 12px;
}

.todo-list {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.todo {
  position: relative;
  display: flex;
  gap: 12px;
  padding: 13px 14px 12px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface);
  transition: border-color 0.16s ease, box-shadow 0.16s ease, background 0.16s ease;
}
.todo:hover {
  border-color: #d9d6cb;
  box-shadow: var(--shadow-sm);
  background: var(--surface-2);
}
.todo-bar {
  width: 3px;
  border-radius: 99px;
  flex: none;
  background: var(--line);
  align-self: stretch;
}
.is-urgent .todo-bar {
  background: var(--crisis);
}
.is-warn .todo-bar {
  background: #d9a441;
}
.is-normal .todo-bar {
  background: #c9cec9;
}

.todo-main {
  flex: 1;
  min-width: 0;
}
.todo-top {
  display: flex;
  align-items: center;
  gap: 7px;
}
.level {
  height: 20px;
  font-size: 10.5px;
}
.todo-time {
  margin-left: auto;
  font-size: 11px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}
.todo-title {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.5;
  margin-top: 7px;
  color: var(--ink);
}
.todo-content {
  margin-top: 3px;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.todo-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
}
.patient {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--muted);
}
.todo-actions {
  display: flex;
  gap: 6px;
}

.panel-foot {
  padding: 9px 16px;
  border-top: 1px solid var(--line-soft);
  font-size: 11px;
  color: var(--muted-2);
  background: var(--surface-2);
}

/* ---------- 侧栏 ---------- */
.side {
  display: flex;
  flex-direction: column;
  gap: 12px;
  position: sticky;
  top: 88px;
}
.side-card {
  padding: 14px;
}
.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 11px;
}
.side-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.conn-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 10.5px;
  color: var(--muted);
  padding: 2px 7px;
  border-radius: 99px;
  background: var(--surface-3);
}
.conn-pill .conn-dot {
  width: 6px;
  height: 6px;
  border-radius: 99px;
  background: var(--muted-2);
}
.conn-pill.tone-connected {
  color: #0f7a5c;
  background: #eaf6f1;
}
.conn-pill.tone-connected .conn-dot {
  background: #17a673;
}
.conn-pill.tone-reconnecting,
.conn-pill.tone-connecting {
  color: var(--warn);
  background: var(--warn-soft);
}
.conn-pill.tone-reconnecting .conn-dot,
.conn-pill.tone-connecting .conn-dot {
  background: var(--warn);
  animation: blink 1.4s ease infinite;
}
.conn-pill.tone-offline {
  color: var(--crisis);
  background: var(--crisis-soft);
}
.conn-pill.tone-offline .conn-dot {
  background: var(--crisis);
}
@keyframes blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.3;
  }
}

.conn-meta {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 6px;
  padding: 9px 0 11px;
  border-bottom: 1px dashed var(--line-soft);
}
.meta-row {
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.meta-row span {
  font-size: 10px;
  color: var(--muted-2);
}
.meta-row strong {
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.feed {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: 216px;
  overflow-y: auto;
  margin: 8px -4px 0;
  padding: 0 4px;
}
.feed-empty {
  font-size: 11.5px;
  color: var(--muted-2);
  line-height: 1.7;
  padding: 6px 0 2px;
}
.feed-item {
  display: flex;
  gap: 8px;
  padding: 6px 0;
}
.feed-dot {
  width: 5px;
  height: 5px;
  border-radius: 99px;
  margin-top: 7px;
  flex: none;
  background: var(--muted-2);
}
.feed-dot.ev-alert {
  background: var(--crisis);
}
.feed-dot.ev-ai_transfer {
  background: var(--info);
}
.feed-dot.ev-todo_refresh {
  background: var(--primary);
}
.feed-body {
  min-width: 0;
}
.feed-title {
  font-size: 11.5px;
  color: var(--ink-2);
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.feed-meta {
  font-size: 10px;
  color: var(--muted-2);
}

.side-note {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px dashed var(--line-soft);
  font-size: 10.5px;
  color: var(--muted-2);
  line-height: 1.65;
}

.crisis-card {
  background: linear-gradient(180deg, #fdf8f2, #ffffff 60%);
  border-color: #efe4d3;
}
.crisis-card .side-title {
  color: var(--warn);
}
.steps {
  margin: 0;
  padding-left: 18px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 11.5px;
  color: var(--muted);
  line-height: 1.65;
}
.steps strong {
  display: block;
  color: var(--ink-2);
  font-size: 12px;
  font-weight: 600;
}
.hotline {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  padding: 6px 11px;
  border-radius: 8px;
  background: var(--surface);
  border: 1px solid #efe4d3;
  font-size: 11.5px;
  color: var(--warn);
  font-variant-numeric: tabular-nums;
}
.hotline:hover {
  background: var(--warn-soft);
}

/* ---------- 列表动画 ---------- */
.list-enter-from {
  opacity: 0;
  transform: translateY(-4px);
}
.list-enter-active {
  transition: opacity 0.22s ease, transform 0.22s ease;
}
.list-leave-active {
  transition: opacity 0.18s ease;
  position: absolute;
  width: 100%;
}
.list-leave-to {
  opacity: 0;
}
.list-move {
  transition: transform 0.24s ease;
}

/* ---------- 响应式 ---------- */
@media (max-width: 1240px) {
  .stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .columns {
    grid-template-columns: minmax(0, 1fr) 292px;
  }
}
@media (max-width: 1024px) {
  .columns {
    grid-template-columns: 1fr;
  }
  .side {
    position: static;
    display: grid;
    grid-template-columns: 1fr 1fr;
  }
}
@media (max-width: 700px) {
  .stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .side {
    grid-template-columns: 1fr;
  }
  .hero-text h2 {
    font-size: 20px;
  }
}
</style>
