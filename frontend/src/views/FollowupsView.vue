<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import AppDrawer from '../components/AppDrawer.vue'
import Pager from '../components/Pager.vue'
import FollowupCreateDialog from '../components/FollowupCreateDialog.vue'
import { followupApi } from '../lib/api'
import { usePagedQuery } from '../composables/usePagedQuery'
import { canEditBusiness } from '../stores/session'
import { toast } from '../stores/toast'
import { fmtDateTime, followupTypeName, initials, timeAgo } from '../lib/format'

const stats = ref(null)
const statsLoading = ref(false)

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize, reset } =
  usePagedQuery(
    followupApi.page,
    { keyword: '', followupType: '', isAbnormal: '', startDate: '', endDate: '' },
    { pageSize: 10 }
  )

const TYPE_OPTIONS = [
  { value: '', label: '全部方式' },
  { value: 1, label: '微信' },
  { value: 2, label: '电话' },
  { value: 3, label: '现场' },
]

const detailOpen = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const createOpen = ref(false)

let searchTimer = null

const statCards = computed(() => {
  const s = stats.value || {}
  return [
    { key: 'today', label: '今日随访', value: s.todayCount ?? '—', unit: '次', icon: 'phone', hint: '含微信 / 电话 / 现场' },
    { key: 'month', label: '本月随访', value: s.monthCount ?? '—', unit: '次', icon: 'calendar', hint: '自然月累计' },
    { key: 'total', label: '累计随访', value: s.totalCount ?? '—', unit: '次', icon: 'fileText', hint: '全量记录' },
    { key: 'pending', label: '待随访患者', value: s.pendingPatientCount ?? '—', unit: '人', icon: 'clock', hint: '含随访中' },
    { key: 'warning', label: '流失预警', value: s.warningPatientCount ?? '—', unit: '人', icon: 'alert', tone: 'is-danger', hint: '需优先介入' },
    { key: 'abnormal', label: '本月异常', value: s.abnormalCount ?? '—', unit: '次', icon: 'shieldAlert', tone: 'is-warn', hint: '随访中发现异常' },
  ]
})

const hasFilter = computed(
  () => Boolean(filters.keyword || filters.followupType || filters.isAbnormal || filters.startDate || filters.endDate)
)

async function loadStats() {
  statsLoading.value = true
  try {
    stats.value = await followupApi.statistics()
  } catch {
    /* 统计失败不影响列表 */
  } finally {
    statsLoading.value = false
  }
}

async function refresh() {
  await Promise.allSettled([load(), loadStats()])
  toast.success('已刷新')
}

async function openDetail(row) {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = row
  try {
    detail.value = await followupApi.detail(row.id)
  } catch (e) {
    toast.error(e.message || '详情加载失败')
  } finally {
    detailLoading.value = false
  }
}

async function onCreated() {
  await Promise.allSettled([search(), loadStats()])
}

function quickRange(days) {
  const end = new Date()
  const start = new Date()
  start.setDate(start.getDate() - (days - 1))
  const fmt = (d) => {
    const pad = (n) => String(n).padStart(2, '0')
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
  }
  filters.startDate = fmt(start)
  filters.endDate = fmt(end)
  search()
}

function clearRange() {
  filters.startDate = ''
  filters.endDate = ''
  search()
}

const todayStr = computed(() => {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
})
const activeRange = computed(() => {
  if (!filters.startDate || !filters.endDate) return 0
  if (filters.startDate === filters.endDate && filters.startDate === todayStr.value) return 0
  return -1
})

watch(
  () => filters.keyword,
  () => {
    clearTimeout(searchTimer)
    searchTimer = setTimeout(search, 320)
  }
)

watch(
  () => [filters.followupType, filters.isAbnormal, filters.startDate, filters.endDate],
  () => search()
)

onMounted(() => {
  load()
  loadStats()
})
</script>

<template>
  <div class="page">
    <div class="stat-grid">
      <div v-for="c in statCards" :key="c.key" class="stat" :class="c.tone">
        <div class="stat-top">
          <AppIcon :name="c.icon" :size="14" />
          {{ c.label }}
        </div>
        <div class="stat-value">
          {{ c.value }}<small>{{ c.unit }}</small>
        </div>
        <div class="stat-hint">{{ c.hint }}</div>
      </div>
    </div>

    <section class="panel">
      <div class="toolbar">
        <label class="search-box">
          <AppIcon name="search" :size="15" />
          <input v-model="filters.keyword" class="input" placeholder="患者姓名" />
        </label>

        <select v-model="filters.followupType" class="control">
          <option v-for="o in TYPE_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
        </select>

        <select v-model="filters.isAbnormal" class="control">
          <option value="">全部结果</option>
          <option :value="0">正常</option>
          <option :value="1">异常</option>
        </select>

        <div class="range">
          <input v-model="filters.startDate" type="date" class="control control-date" />
          <span class="range-sep">→</span>
          <input v-model="filters.endDate" type="date" class="control control-date" />
        </div>

        <div class="quick">
          <button class="quick-btn" @click="quickRange(7)">近 7 天</button>
          <button class="quick-btn" @click="quickRange(30)">近 30 天</button>
          <button
            v-if="filters.startDate || filters.endDate"
            class="quick-btn is-active"
            @click="clearRange"
          >
            清除
          </button>
        </div>

        <div class="grow" />

        <button class="icon-btn" title="刷新" :disabled="loading" @click="refresh">
          <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
        </button>
        <button v-if="canEditBusiness" class="btn btn-primary" @click="createOpen = true">
          <AppIcon name="plus" :size="15" />
          登记随访
        </button>
      </div>

      <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th style="min-width: 152px">患者</th>
              <th style="min-width: 84px">方式</th>
              <th style="min-width: 140px">随访时间</th>
              <th style="min-width: 172px">内容摘要</th>
              <th style="min-width: 108px">顾问</th>
              <th style="min-width: 104px">依从性 / 完成度</th>
              <th style="min-width: 82px">结果</th>
              <th style="min-width: 106px">下次随访</th>
            </tr>
          </thead>
          <tbody>
            <template v-if="loading">
              <tr v-for="n in 6" :key="`sk-${n}`">
                <td colspan="8"><div class="skeleton" style="height: 18px" /></td>
              </tr>
            </template>
            <template v-else>
              <tr v-for="row in list" :key="row.id" class="is-clickable" @click="openDetail(row)">
                <td>
                  <div class="person">
                    <span class="person-avatar">{{ initials(row.patientName) }}</span>
                    <div class="cell-main">
                      <span class="cell-title">{{ row.patientName || '—' }}</span>
                      <span class="cell-sub">{{ row.patientPhone || `ID ${row.patientId}` }}</span>
                    </div>
                  </div>
                </td>
                <td>
                  <span class="badge badge-outline">{{ followupTypeName(row.followupType) }}</span>
                </td>
                <td class="nowrap">
                  <div class="cell-main">
                    <span style="font-size: 12.5px">{{ fmtDateTime(row.followupDate) }}</span>
                    <span class="cell-sub">{{ timeAgo(row.followupDate) }}</span>
                  </div>
                </td>
                <td>
                  <span class="summary-cell">{{ row.contentSummary || '—' }}</span>
                </td>
                <td>
                  <span style="font-size: 12.5px">{{ row.consultantName || '—' }}</span>
                </td>
                <td>
                  <span class="compliance">
                    <span v-for="n in 5" :key="n" class="pip" :class="{ 'is-on': n <= Number(row.complianceScore || 0) }" />
                  </span>
                  <span class="cell-sub">{{ row.completionRate == null ? '完成度未记录' : `完成度 ${row.completionRate}%` }}</span>
                </td>
                <td>
                  <span class="badge" :class="Number(row.isAbnormal) === 1 ? 'badge-red' : 'badge-teal'">
                    {{ Number(row.isAbnormal) === 1 ? '异常' : '正常' }}
                  </span>
                </td>
                <td class="nowrap" style="font-size: 12.5px">{{ row.nextFollowupDate || '—' }}</td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div v-if="isEmpty" class="empty">
        <div class="empty-mark"><AppIcon name="phone" :size="20" /></div>
        <div class="empty-title">没有符合条件的随访记录</div>
        <div class="empty-desc">{{ hasFilter ? '试试放宽时间范围或换个筛选条件' : '还没有随访记录，点右上角登记第一条' }}</div>
      </div>

      <Pager
        v-if="!isEmpty"
        :page-num="pageNum"
        :pages="pages"
        :total="total"
        :page-size="pageSize"
        @change="goTo"
        @size="changeSize"
      />
    </section>

    <FollowupCreateDialog :open="createOpen" @close="createOpen = false" @saved="onCreated" />

    <AppDrawer
      :open="detailOpen"
      title="随访详情"
      :subtitle="detail ? `${detail.patientName || '患者'} · ${fmtDateTime(detail.followupDate)}` : ''"
      width="620px"
      @close="detailOpen = false"
    >
      <div v-if="detailLoading" class="loading-line">
        <span class="spinner" />
        正在读取…
      </div>
      <div v-else-if="detail" class="detail-body">
        <div class="detail-flags">
          <span class="badge badge-outline">{{ followupTypeName(detail.followupType) }}</span>
          <span class="badge" :class="Number(detail.isAbnormal) === 1 ? 'badge-red' : 'badge-teal'">
            {{ Number(detail.isAbnormal) === 1 ? '发现异常' : '结果正常' }}
          </span>
          <span class="badge badge-blue">依从性 {{ detail.complianceScore ?? '—' }}/5</span>
          <span class="badge badge-outline">训练完成度 {{ detail.completionRate == null ? '未记录' : detail.completionRate + '%' }}</span>
        </div>

        <div class="kv">
          <div class="kv-item">
            <span class="kv-label">患者</span>
            <span class="kv-value">{{ detail.patientName || '—' }}</span>
          </div>
          <div class="kv-item">
            <span class="kv-label">联系电话</span>
            <span class="kv-value">{{ detail.patientPhone || '—' }}</span>
          </div>
          <div class="kv-item">
            <span class="kv-label">随访顾问</span>
            <span class="kv-value">{{ detail.consultantName || '—' }}</span>
          </div>
          <div class="kv-item">
            <span class="kv-label">负责医生</span>
            <span class="kv-value">{{ detail.doctorName || '—' }}</span>
          </div>
          <div class="kv-item">
            <span class="kv-label">随访时间</span>
            <span class="kv-value">{{ fmtDateTime(detail.followupDate) }}</span>
          </div>
          <div class="kv-item">
            <span class="kv-label">下次随访</span>
            <span class="kv-value">{{ detail.nextFollowupDate || '未安排' }}</span>
          </div>
        </div>

        <div class="block">
          <div class="block-title">内容摘要</div>
          <p class="block-text">{{ detail.contentSummary || '未填写' }}</p>
        </div>

        <div v-if="detail.symptomText" class="block">
          <div class="block-title">症状记录</div>
          <p class="block-text">{{ detail.symptomText }}</p>
        </div>

        <div v-if="detail.details?.length" class="block">
          <div class="block-title">逐题明细</div>
          <div class="detail-list">
            <div v-for="(d, i) in detail.details" :key="i" class="detail-row">
              <span class="detail-q">{{ d.questionText || d.question || `第 ${i + 1} 题` }}</span>
              <span class="detail-a">{{ d.answerText || d.answer || '—' }}</span>
            </div>
          </div>
        </div>

        <div v-if="detail.remark" class="block">
          <div class="block-title">备注</div>
          <p class="block-text">{{ detail.remark }}</p>
        </div>

        <p class="detail-foot">记录创建于 {{ fmtDateTime(detail.createTime) }}</p>
      </div>
    </AppDrawer>
  </div>
</template>

<style scoped>
.range {
  display: flex;
  align-items: center;
  gap: 6px;
}
.range-sep {
  color: var(--muted-2);
  font-size: 12px;
}
.control-date {
  width: 132px;
  font-size: 12px;
}
.quick {
  display: flex;
  gap: 4px;
}
.quick-btn {
  height: 30px;
  padding: 0 9px;
  border-radius: 8px;
  border: 1px solid var(--line);
  background: var(--surface);
  font-size: 12px;
  color: var(--muted);
  transition: all 0.15s ease;
}
.quick-btn:hover {
  color: var(--primary);
  border-color: var(--primary-line, rgba(15, 118, 110, 0.3));
}
.quick-btn.is-active {
  color: var(--primary);
  border-color: var(--primary-line, rgba(15, 118, 110, 0.3));
  background: var(--primary-soft, rgba(15, 118, 110, 0.06));
}
.summary-cell {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 12.5px;
  color: var(--ink-2);
  line-height: 1.5;
}
.compliance {
  display: inline-flex;
  gap: 3px;
}
.pip {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--line);
}
.pip.is-on {
  background: var(--primary);
}
.detail-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.detail-flags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.block {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.block-title {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--muted);
}
.block-text {
  font-size: 13px;
  line-height: 1.7;
  color: var(--ink-2);
  white-space: pre-wrap;
  padding: 11px 13px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  border-radius: 10px;
}
.detail-list {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--line-soft);
  border-radius: 10px;
  overflow: hidden;
}
.detail-row {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: 12px;
  padding: 9px 12px;
  font-size: 12.5px;
  border-bottom: 1px solid var(--line-soft);
}
.detail-row:last-child {
  border-bottom: 0;
}
.detail-q {
  color: var(--ink-2);
}
.detail-a {
  color: var(--muted);
}
.detail-foot {
  font-size: 11.5px;
  color: var(--muted-2);
  border-top: 1px solid var(--line-soft);
  padding-top: 12px;
}
@media (max-width: 760px) {
  .range,
  .quick {
    width: 100%;
  }
  .control-date {
    flex: 1;
    width: auto;
  }
}
</style>
