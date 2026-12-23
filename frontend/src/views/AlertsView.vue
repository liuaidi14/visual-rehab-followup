<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import AppModal from '../components/AppModal.vue'
import Pager from '../components/Pager.vue'
import { alertApi } from '../lib/api'
import { usePagedQuery } from '../composables/usePagedQuery'
import { canEditBusiness, session } from '../stores/session'
import { toast } from '../stores/toast'
import { alertTypeName, fmtDateTime, levelTone, timeAgo } from '../lib/format'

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

const handleOpen = ref(false)
const target = ref(null)
const busy = ref(false)
const form = reactive({ handleRemark: '' })
const formError = ref('')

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
    await alertApi.handle(target.value.id, form.handleRemark.trim())
    toast.success('预警已标记处理')
    handleOpen.value = false
    await Promise.allSettled([load(), loadUnhandled()])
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
    const generated = typeof data === 'number' ? data : data?.generated ?? 0
    toast.success(generated ? `扫描完成，新增 ${generated} 条预警` : '扫描完成，暂无新预警')
    await Promise.allSettled([load(), loadUnhandled()])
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
                <span class="alert-patient">{{ row.patientName || '—' }}</span>
                <span class="alert-time">{{ timeAgo(row.createTime) }}</span>
                <span v-if="Number(row.handleStatus) === 1" class="badge badge-teal done-flag">
                  <AppIcon name="check" :size="11" />
                  已处理
                </span>
              </div>
              <p class="alert-content">{{ row.alertContent }}</p>
              <div v-if="Number(row.handleStatus) === 1" class="alert-handled">
                <AppIcon name="checkCircle" :size="13" />
                <span>{{ row.handleUserName || '顾问' }} 于 {{ fmtDateTime(row.handleTime) }} 处理</span>
                <span v-if="row.handleRemark" class="handled-remark">「{{ row.handleRemark }}」</span>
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
          <span class="label">处置说明</span>
          <textarea
            v-model="form.handleRemark"
            class="textarea"
            rows="4"
            placeholder="例如：已电话联系家长，遮盖时间已补足，约定下周三复查"
          />
        </label>
        <div v-if="formError" class="form-error">{{ formError }}</div>
        <p class="form-note">处理记录会写进患者的随访留痕，处置说明越具体，后续交接越省事。</p>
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
