<script setup>
import { computed, onMounted, ref } from 'vue'
import AppIcon from '../../components/AppIcon.vue'
import { portalApi } from '../../lib/api'
import { fmtDate, fmtDateTime } from '../../lib/format'

const loading = ref(true)
const error = ref('')
const plans = ref([])
const records = ref([])
const total = ref(0)
const pageNum = ref(1)
const loadingMore = ref(false)

const TYPE_NAMES = { 1: '微信随访', 2: '电话随访', 3: '面访', 4: '我主动打卡' }
const typeName = (t) => TYPE_NAMES[Number(t)] || '随访'

const hasMore = computed(() => records.value.length < total.value)

function planTone(days) {
  if (days === null || days === undefined) return 'normal'
  if (days < 0) return 'late'
  if (days === 0) return 'today'
  return 'normal'
}

function planText(days) {
  if (days === null || days === undefined) return ''
  if (days < 0) return `逾期 ${Math.abs(days)} 天`
  if (days === 0) return '今天'
  return `${days} 天后`
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [planList, page] = await Promise.all([
      portalApi.plans(),
      portalApi.followups({ pageNum: 1, pageSize: 10 }),
    ])
    plans.value = planList || []
    records.value = page?.list || []
    total.value = Number(page?.total || 0)
    pageNum.value = 1
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}

async function loadMore() {
  if (loadingMore.value || !hasMore.value) return
  loadingMore.value = true
  try {
    const next = pageNum.value + 1
    const page = await portalApi.followups({ pageNum: next, pageSize: 10 })
    records.value = records.value.concat(page?.list || [])
    total.value = Number(page?.total || 0)
    pageNum.value = next
  } catch {
    /* 加载更多失败不打断浏览 */
  } finally {
    loadingMore.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="records">
    <header class="head">
      <h1>我的记录</h1>
      <p class="sub">随访计划和每一次沟通都留在这里</p>
    </header>

    <div v-if="loading" class="stack">
      <div class="skeleton" style="height: 74px; border-radius: 14px" />
      <div class="skeleton" style="height: 120px; border-radius: 14px" />
    </div>

    <div v-else-if="error" class="empty">
      <div class="empty-mark"><AppIcon name="alert" :size="20" /></div>
      <p class="empty-title">加载失败</p>
      <p class="empty-desc">{{ error }}</p>
      <button class="btn btn-ghost btn-sm" @click="load">重试</button>
    </div>

    <template v-else>
      <section v-if="plans.length" class="block">
        <h2 class="block-title">接下来的随访</h2>
        <div class="plan-list">
          <div v-for="p in plans" :key="p.id" class="plan" :class="`tone-${planTone(p.daysToFollowup)}`">
            <div class="plan-date">
              <strong>{{ fmtDate(p.nextFollowupDate) }}</strong>
              <span>{{ p.followupFrequency || '按计划' }}</span>
            </div>
            <div class="plan-right">
              <span class="plan-chip">{{ planText(p.daysToFollowup) }}</span>
              <span v-if="p.consultantName" class="plan-who">{{ p.consultantName }}</span>
            </div>
          </div>
        </div>
      </section>

      <section class="block">
        <div class="block-head">
          <h2 class="block-title">随访记录</h2>
          <span v-if="total" class="hint">共 {{ total }} 次</span>
        </div>

        <div v-if="!records.length" class="empty">
          <div class="empty-mark"><AppIcon name="inbox" :size="20" /></div>
          <p class="empty-title">还没有随访记录</p>
          <p class="empty-desc">顾问第一次联系你之后，这里就会留痕</p>
        </div>

        <ol v-else class="timeline">
          <li v-for="r in records" :key="r.id" class="tl-item">
            <span class="tl-dot" :class="{ 'is-self': r.selfReported === 1 }" />
            <div class="tl-card">
              <div class="tl-top">
                <span class="tl-type">{{ typeName(r.followupType) }}</span>
                <span class="tl-time">{{ fmtDateTime(r.followupDate) }}</span>
              </div>
              <p v-if="r.contentSummary" class="tl-text">{{ r.contentSummary }}</p>
              <div class="tl-foot">
                <span v-if="r.consultantName">{{ r.consultantName }}</span>
                <span v-if="r.nextFollowupDate" class="tl-next">
                  下次 {{ fmtDate(r.nextFollowupDate) }}
                </span>
              </div>
            </div>
          </li>
        </ol>

        <button v-if="hasMore" class="btn btn-ghost btn-block btn-sm more" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : `加载更多（还有 ${total - records.length} 条）` }}
        </button>
      </section>
    </template>
  </div>
</template>

<style scoped>
.records {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.head h1 {
  font-family: var(--font-display);
  font-size: 24px;
  letter-spacing: 0.02em;
}
.sub {
  font-size: 12.5px;
  color: var(--muted);
  margin-top: 2px;
}
.stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.block {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.block-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}
.block-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
  letter-spacing: 0.06em;
}

.plan-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.plan {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 11px 13px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-left: 3px solid var(--primary);
  border-radius: 12px;
}
.plan.tone-late {
  border-left-color: var(--crisis);
}
.plan.tone-today {
  border-left-color: var(--warn);
}
.plan-date {
  display: flex;
  flex-direction: column;
}
.plan-date strong {
  font-size: 14px;
  font-weight: 600;
}
.plan-date span {
  font-size: 11.5px;
  color: var(--muted);
}
.plan-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}
.plan-chip {
  font-size: 11.5px;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--primary-soft);
  color: var(--primary-ink);
}
.plan.tone-late .plan-chip {
  background: var(--crisis-soft);
  color: var(--crisis);
}
.plan.tone-today .plan-chip {
  background: var(--warn-soft);
  color: var(--warn);
}
.plan-who {
  font-size: 11px;
  color: var(--muted-2);
}

.timeline {
  list-style: none;
  margin: 0;
  padding: 0 0 0 18px;
  position: relative;
}
.timeline::before {
  content: '';
  position: absolute;
  left: 4px;
  top: 6px;
  bottom: 6px;
  width: 1px;
  background: var(--line);
}
.tl-item {
  position: relative;
  padding-bottom: 10px;
}
.tl-dot {
  position: absolute;
  left: -18px;
  top: 14px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--surface);
  border: 2px solid var(--primary);
  box-sizing: content-box;
}
.tl-dot.is-self {
  border-color: var(--warn);
}
.tl-card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 10px 12px 9px;
}
.tl-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.tl-type {
  font-size: 12px;
  font-weight: 600;
  color: var(--primary-ink);
}
.tl-time {
  font-size: 11px;
  color: var(--muted-2);
}
.tl-text {
  font-size: 13px;
  color: var(--ink-2);
  margin-top: 3px;
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 4;
  line-clamp: 4;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.tl-foot {
  display: flex;
  gap: 10px;
  margin-top: 5px;
  font-size: 11px;
  color: var(--muted);
}
.tl-next {
  color: var(--primary-ink);
}
.more {
  margin-top: 2px;
}
</style>
