<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import AppModal from '../components/AppModal.vue'
import Pager from '../components/Pager.vue'
import { alertApi } from '../lib/api'
import { usePagedQuery } from '../composables/usePagedQuery'
import { canEditBusiness, session } from '../stores/session'
import { toast } from '../stores/toast'
import { HANDLE_RESULTS, alertTypeName, fmtDateTime, levelTone, timeAgo } from '../lib/format'

const isAdmin = computed(() => Number(session.user?.role) === 4)

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize } =
  usePagedQuery(alertApi.page, { alertType: '', alertLevel: '', handleStatus: '' }, { pageSize: 10 })

const TYPE_OPTIONS = [
  { value: '', label: '全部类型' },
  { value: 1, label: '流失预警' },
  { value: 2, label: '集中空档' },
  { value: 3, label: '异常指标' },
  { value: 4, label: '飞单嫌疑' },
]
const LEVEL_OPTIONS = [
  { value: '', label: '全部等级' },
  { value: 1, label: '普通' },
  { value: 2, label: '重要' },
  { value: 3, label: '紧急' },
]

// 只有「未处理」有全局准确数字（后端专门给了计数接口）；
// 全部/已处理挂 count 会跟着当页筛选变，反而误导
const tabs = computed(() => [
  { key: '', label: '全部', count: null },
  { key: 0, label: '未处理', count: unhandledCount.value },
  { key: 1, label: '已处理', count: null },
])

const unhandledCount = ref(0)
const scanning = ref(false)
const effectStats = ref(null)

const handleOpen = ref(false)
const target = ref(null)
const busy = ref(false)
const form = reactive({ handleRemark: '', handleResult: '' })
const formError = ref('')

async function loadEffectStats() {
  if (!isAdmin.value) return
  try {
    effectStats.value = await alertApi.effectStats()
  } catch {
    /* 统计失败不影响列表（非管理员不请求，避免越权与噪音） */
  }
}

function pctText(v) {
  if (v == null) return '—'
  return `${Math.round(Number(v) * 100)}%`
}

function deltaText(v) {
  if (v == null) return '—'
  const n = Number(v)
  return `${n > 0 ? '+' : ''}${n}`
}

async function loadUnhandled() {
  try {
    const data = await alertApi.unhandledCount()
    unhandledCount.value = Number(typeof data === 'number' ? data : data?.count || 0)
  } catch {
    /* 忽略 */
  }
}

function setTab(key) {
  if (filters.handleStatus === key) return
  filters.handleStatus = key
  search()
}

function openHandle(row) {
  target.value = row
  form.handleRemark = ''
  form.handleResult = ''
  formError.value = ''
  handleOpen.value = true
}

async function submitHandle() {
  if (!form.handleRemark.trim()) {
    formError.value = '请填写处置说明，便于后续追溯'
    return
  }
  busy.value = true
  formError.value = ''
  try {
    // 处置结果建议选择（用于效果统计）；为兼容旧验收脚本允许不选，后端按 null 存储
    await alertApi.handle(target.value.id, form.handleRemark.trim(), form.handleResult || undefined)
    toast.success('预警已标记处理')
    handleOpen.value = false
    await Promise.allSettled([load(), loadUnhandled(), loadEffectStats()])
  } catch (e) {
    formError.value = e.message || '处理失败'
  } finally {
    busy.value = false
  }
}

async function runScan() {
  scanning.value = true
  try {
    const data = await alertApi.scan()
    const lost = Number(data?.lostAlertCount || 0)
    const gap = Number(data?.gapAlertCount || 0)
    const close = Number(data?.closeAlertCount || 0)
    const risk = Number(data?.adherenceRiskCount || 0)
    const generated = typeof data === 'number' ? data : Number(data?.generated ?? lost + gap + close + risk)
    if (generated) {
      toast.success(`扫描完成，新增 ${generated} 条（流失 ${lost} / 空档 ${gap} / 飞单 ${close} / 依从性风险 ${risk}）`)
    } else {
      toast.success('扫描完成，暂无新预警')
    }
    await Promise.allSettled([load(), loadUnhandled(), loadEffectStats()])
  } catch (e) {
    toast.error(e.message || '扫描失败')
  } finally {
    scanning.value = false
  }
}

function quickScan() {
  runScan()
}

watch(
  () => [filters.alertType, filters.alertLevel],
  () => search()
)

onMounted(() => {
  load()
  loadUnhandled()
  loadEffectStats()
})
</script>

<template>
  <div class="page">
    <section class="panel">
      <div class="head-row">
        <div class="tabs tabs-plain">
          <button
            v-for="t in tabs"
            :key="String(t.key)"
            class="tab"
            :class="{ 'is-active': filters.handleStatus === t.key }"
            @click="setTab(t.key)"
          >
            {{ t.label }}
            <span v-if="t.count != null" class="tab-count">{{ t.count }}</span>
          </button>
        </div>

        <div class="grow" />

        <select v-model="filters.alertType" class="control">
          <option v-for="o in TYPE_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
        </select>
        <select v-model="filters.alertLevel" class="control">
          <option v-for="o in LEVEL_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
        </select>

        <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
          <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
        </button>

        <button v-if="isAdmin" class="btn btn-ghost" :disabled="scanning" @click="quickScan">
          <AppIcon v-if="!scanning" name="activity" :size="15" />
          <span v-else class="spinner" />
          {{ scanning ? '扫描中' : '手动扫描' }}
        </button>
      </div>

      <div v-if="effectStats" class="effect-strip">
        <span class="effect-title">近 30 天干预效果</span>
        <span>已处理 <strong>{{ effectStats.handled?.total ?? 0 }}</strong> 条</span>
        <span>可评估 <strong>{{ effectStats.handled?.evaluable ?? 0 }}</strong> 条</span>
        <span>处置后均值变化 <strong>{{ deltaText(effectStats.handled?.avgDelta) }}</strong></span>
        <span>依从性回升占比 <strong>{{ pctText(effectStats.handled?.riseRate) }}</strong></span>
        <span class="effect-sep" />
        <span>未处置对照均值变化 <strong>{{ deltaText(effectStats.unhandled?.avgDelta) }}</strong>（{{ effectStats.unhandled?.evaluable ?? 0 }} 条可评估）</span>
      </div>

      <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

      <div class="alert-list">
        <template v-if="loading">
          <div v-for="n in 5" :key="`sk-${n}`" class="alert-card">
            <div class="skeleton" style="height: 16px; width: 40%" />
            <div class="skeleton" style="height: 30px; margin-top: 8px" />
          </div>
        </template>

        <template v-else>
          <article
            v-for="row in list"
            :key="row.id"
            class="alert-card"
            :class="[`lv-${row.alertLevel}`, { 'is-done': Number(row.handleStatus) === 1 }]"
          >
            <div class="alert-main">
              <div class="alert-top">
                <span class="badge" :class="levelTone(row.alertLevel)">
                  {{ row.alertLevel >= 3 ? '紧急' : row.alertLevel === 2 ? '重要' : '普通' }}
                </span>
                <span class="badge badge-outline">{{ alertTypeName(row.alertType) }}</span>
                <span v-if="row.ruleName" class="badge badge-outline">{{ row.ruleName }}</span>
                <span v-if="row.riskScore != null" class="badge badge-amber">风险分 {{ row.riskScore }}</span>
                <span class="alert-patient">{{ row.patientName || '—' }}</span>
                <span class="alert-time">{{ timeAgo(row.createTime) }}</span>
                <span v-if="Number(row.handleStatus) === 1" class="badge badge-teal done-flag">
                  <AppIcon name="check" :size="11" />
                  已处理
                </span>
              </div>
              <p class="alert-content">{{ row.alertContent }}</p>

              <details
                v-if="row.evidence && row.evidence.factors && row.evidence.factors.length"
                class="ev-box"
              >
                <summary>评分依据（可解释因子）</summary>
                <ul class="ev-list">
                  <li v-for="f in row.evidence.factors" :key="f.code">
                    {{ f.name }}：权重 {{ f.weight }} → 贡献 +{{ f.contribution }}
                  </li>
                </ul>
                <p v-if="row.evidence.window" class="ev-window">
                  窗口：打卡 {{ row.evidence.window.checkins14 }} 次，近 7 日均值 {{ row.evidence.window.avg7 }}/5，
                  趋势 {{ row.evidence.window.slope }}/日，缺卡 {{ row.evidence.window.missingDays }} 天，
                  未达标 {{ row.evidence.window.badDays }} 次，逾期 {{ row.evidence.window.overdueDays }} 天
                </p>
              </details>

              <div v-if="row.intervention" class="iv-box">
                <div class="iv-head">
                  <strong>个性化干预建议</strong>
                  <span class="badge" :class="row.intervention.source === 'rag' ? 'badge-teal' : 'badge-outline'">
                    {{ row.intervention.source === 'rag' ? 'RAG 检索' : '规则模板' }}
                  </span>
                </div>
                <p class="iv-text">{{ row.intervention.suggestion }}</p>
                <p v-if="row.intervention.refs && row.intervention.refs.length" class="iv-refs">
                  依据：
                  <span v-for="(r, i) in row.intervention.refs" :key="i">
                    [{{ i + 1 }}] {{ r.title || r.code || ('片段 ' + r.chunkId) }}{{ i < row.intervention.refs.length - 1 ? '；' : '' }}
                  </span>
                </p>
              </div>

              <div v-if="Number(row.handleStatus) === 1" class="alert-handled">
                <AppIcon name="checkCircle" :size="13" />
                <span>{{ row.handleUserName || '顾问' }} 于 {{ fmtDateTime(row.handleTime) }} 处理</span>
                <span v-if="row.handleResultName" class="badge badge-outline">{{ row.handleResultName }}</span>
                <span v-if="row.handleRemark" class="handled-remark">「{{ row.handleRemark }}」</span>
                <span v-if="row.afterCompliance != null" class="after-cmp">
                  处置后 7 天依从性 {{ row.afterCompliance }}/5
                  <template v-if="row.complianceDelta != null">（{{ deltaText(row.complianceDelta) }}）</template>
                </span>
                <span v-else class="after-cmp is-muted">处置后回访数据不足，暂无法评估</span>
              </div>
            </div>

            <div class="alert-side">
              <span v-if="row.consultantName" class="side-consultant">{{ row.consultantName }}</span>
              <button
                v-if="Number(row.handleStatus) !== 1 && canEditBusiness"
                class="btn btn-sm btn-primary"
                @click="openHandle(row)"
              >
                处理
              </button>
              <span v-else-if="Number(row.handleStatus) === 1" class="side-done">已完成</span>
            </div>
          </article>
        </template>
      </div>

      <div v-if="isEmpty" class="empty">
        <div class="empty-mark"><AppIcon name="shield" :size="20" /></div>
        <div class="empty-title">{{ filters.handleStatus === 0 ? '没有未处理的预警' : '这里还没有预警' }}</div>
        <div class="empty-desc">
          {{ filters.handleStatus === 0 ? '所有预警都已闭环，保持这个状态' : '系统每天自动扫描流失与异常指标' }}
        </div>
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

    <AppModal
      :open="handleOpen"
      title="处理预警"
      :desc="target ? `${target.patientName || '患者'} · ${alertTypeName(target.alertType)}` : ''"
      width="480px"
      @close="handleOpen = false"
    >
      <div v-if="target" class="handle-body">
        <div class="handle-quote">{{ target.alertContent }}</div>
        <label class="field">
          <span class="label">处置结果（建议选择，用于效果统计）</span>
          <select v-model="form.handleResult" class="select">
            <option value="">未选择</option>
            <option v-for="o in HANDLE_RESULTS" :key="o.value" :value="o.value">{{ o.label }}</option>
          </select>
        </label>
        <label class="field">
          <span class="label">处置说明</span>
          <textarea
            v-model="form.handleRemark"
            class="textarea"
            rows="4"
            placeholder="例如：已电话联系家长，遮盖时间已补足，约定下周三复查"
          />
        </label>
        <div v-if="formError" class="form-error">{{ formError }}</div>
        <p class="form-note">处置结果与说明会写入预警记录并同步操作日志；系统会在处置后 7 天自动对比依从性变化，用于评估干预是否有效。</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost" @click="handleOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitHandle">
          <span v-if="busy" class="spinner" />
          {{ busy ? '提交中' : '确认已处理' }}
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.head-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-bottom: 1px solid var(--line-soft);
}
.tabs-plain {
  padding: 0;
}
.alert-list {
  display: flex;
  flex-direction: column;
  padding: 12px 14px;
  gap: 8px;
}
.alert-card {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 13px 15px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--line);
  border-radius: 11px;
  background: var(--surface);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.alert-card.lv-2 {
  border-left-color: var(--warn);
}
.alert-card.lv-3 {
  border-left-color: var(--crisis);
}
.alert-card.is-done {
  background: var(--surface-2);
  border-left-color: var(--line);
}
.alert-card:hover {
  box-shadow: var(--shadow-xs);
}
.alert-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.alert-top {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
.alert-patient {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.alert-time {
  font-size: 11.5px;
  color: var(--muted-2);
}
.done-flag {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.alert-content {
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--ink-2);
}
.alert-handled {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 11.5px;
  color: var(--muted);
  padding-top: 6px;
  border-top: 1px dashed var(--line-soft);
}
.handled-remark {
  color: var(--ink-2);
}
.alert-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 7px;
  flex-shrink: 0;
}
.side-consultant {
  font-size: 11.5px;
  color: var(--muted-2);
}
.side-done {
  font-size: 11.5px;
  color: var(--muted-2);
}
.effect-strip {
  display: flex;
  align-items: center;
  gap: 7px 14px;
  flex-wrap: wrap;
  margin: 12px 14px 0;
  padding: 9px 12px;
  border-radius: 10px;
  border: 1px solid var(--line-soft);
  background: var(--surface-2);
  font-size: 11.5px;
  color: var(--muted);
}
.effect-strip strong {
  color: var(--ink);
  font-weight: 600;
}
.effect-title {
  color: var(--primary-ink);
  font-weight: 600;
}
.effect-sep {
  width: 1px;
  height: 12px;
  background: var(--line);
}
.ev-box {
  font-size: 11.5px;
  color: var(--ink-2);
  border: 1px dashed var(--line-soft);
  border-radius: 8px;
  padding: 6px 9px;
  background: var(--surface-2);
}
.ev-box summary {
  cursor: pointer;
  color: var(--muted);
  user-select: none;
}
.ev-list {
  margin: 6px 0 0;
  padding-left: 16px;
  line-height: 1.7;
}
.ev-window {
  margin-top: 4px;
  color: var(--muted);
  line-height: 1.6;
}
.iv-box {
  border: 1px solid var(--line-soft);
  border-radius: 9px;
  padding: 8px 10px;
  background: var(--surface-2);
}
.iv-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--ink);
}
.iv-text {
  margin-top: 5px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-2);
  white-space: pre-wrap;
}
.iv-refs {
  margin-top: 5px;
  font-size: 11px;
  color: var(--muted);
  line-height: 1.6;
}
.after-cmp {
  color: var(--ink-2);
  font-weight: 600;
}
.after-cmp.is-muted {
  font-weight: 400;
  color: var(--muted-2);
}
.handle-body {
  display: flex;
  flex-direction: column;
  gap: 13px;
}
.handle-quote {
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--ink-2);
  padding: 11px 13px;
  border-radius: 10px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
}
@media (max-width: 760px) {
  .alert-card {
    flex-direction: column;
  }
  .alert-side {
    flex-direction: row;
    align-items: center;
    width: 100%;
    justify-content: space-between;
  }
  .head-row .control {
    flex: 1;
  }
}
</style>
