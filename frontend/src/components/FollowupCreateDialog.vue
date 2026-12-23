<script setup>
import { computed, reactive, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import AppIcon from './AppIcon.vue'
import { followupApi, patientApi } from '../lib/api'
import { toast } from '../stores/toast'
import { initials } from '../lib/format'

const props = defineProps({
  open: { type: Boolean, default: false },
  /** 从患者档案进入时直接带上患者 */
  patient: { type: Object, default: null },
})
const emit = defineEmits(['close', 'saved'])

const TYPES = [
  { value: 1, label: '微信' },
  { value: 2, label: '电话' },
  { value: 3, label: '现场' },
]

/** 训练完成度按需求做成百分比下拉，避免随手填一个没法统计的数 */
const RATES = [100, 75, 50, 25, 0]

const form = reactive({
  followupType: 2,
  followupDate: '',
  contentSummary: '',
  complianceScore: 3,
  completionRate: 100,
  isAbnormal: 0,
  nextFollowupDate: '',
  remark: '',
})

const picked = ref(null)
const keyword = ref('')
const options = ref([])
const searching = ref(false)
const busy = ref(false)
const error = ref('')

let searchTimer = null

const disabled = computed(() => busy.value)

function nowInput() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}`
}

watch(
  () => props.open,
  (open) => {
    if (!open) return
    form.followupType = 2
    form.followupDate = nowInput()
    form.contentSummary = ''
    form.complianceScore = 3
    form.completionRate = 100
    form.isAbnormal = 0
    form.nextFollowupDate = ''
    form.remark = ''
    keyword.value = ''
    options.value = []
    error.value = ''
    busy.value = false
    picked.value = props.patient ? { id: props.patient.id, realName: props.patient.realName } : null
  }
)

function onKeyword() {
  clearTimeout(searchTimer)
  const q = keyword.value.trim()
  if (!q) {
    options.value = []
    return
  }
  searchTimer = setTimeout(async () => {
    searching.value = true
    try {
      const data = await patientApi.page({ keyword: q, pageNum: 1, pageSize: 6 })
      options.value = data?.list || []
    } catch {
      options.value = []
    } finally {
      searching.value = false
    }
  }, 280)
}

function pick(row) {
  picked.value = { id: row.id, realName: row.realName, phone: row.phone }
  keyword.value = ''
  options.value = []
}

async function submit() {
  error.value = ''
  if (!picked.value?.id) {
    error.value = '请选择随访对象'
    return
  }
  if (!form.contentSummary.trim()) {
    error.value = '请填写本次随访内容摘要'
    return
  }
  busy.value = true
  try {
    await followupApi.create({
      patientId: picked.value.id,
      followupType: Number(form.followupType),
      followupDate: form.followupDate ? `${form.followupDate}:00` : null,
      contentSummary: form.contentSummary.trim(),
      complianceScore: Number(form.complianceScore),
      completionRate: Number(form.completionRate),
      isAbnormal: form.isAbnormal ? 1 : 0,
      nextFollowupDate: form.nextFollowupDate || null,
      remark: form.remark.trim() || null,
    })
    toast.success(
      form.isAbnormal ? '随访已登记，并已生成异常预警' : '随访已登记，患者状态与随访计划已同步'
    )
    emit('saved')
    emit('close')
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <AppModal
    :open="open"
    title="登记随访"
    desc="提交后会联动患者随访状态、下次随访计划，异常时自动推送预警"
    width="560px"
    @close="emit('close')"
  >
    <div v-if="error" class="form-error" style="margin-bottom: 12px">{{ error }}</div>

    <div class="field" style="margin-bottom: 13px">
      <label class="label">随访对象 <em class="req">*</em></label>
      <div v-if="picked" class="picked">
        <span class="person-avatar">{{ initials(picked.realName) }}</span>
        <div class="cell-main">
          <span class="cell-title">{{ picked.realName }}</span>
          <span v-if="picked.phone" class="cell-sub">{{ picked.phone }}</span>
        </div>
        <button class="icon-btn" title="重新选择" @click="picked = null">
          <AppIcon name="close" :size="14" />
        </button>
      </div>
      <template v-else>
        <label class="search-box" style="width: 100%">
          <AppIcon name="search" :size="15" />
          <input
            v-model="keyword"
            class="input"
            placeholder="输入姓名或手机号搜索患者"
            @input="onKeyword"
          />
        </label>
        <div v-if="searching" class="hint">搜索中…</div>
        <ul v-else-if="options.length" class="options">
          <li v-for="row in options" :key="row.id" class="option" @click="pick(row)">
            <span class="person-avatar" style="width: 26px; height: 26px; font-size: 10.5px">
              {{ initials(row.realName) }}
            </span>
            <span class="option-name">{{ row.realName }}</span>
            <span class="option-sub">{{ row.phone }}</span>
            <span class="option-sub">{{ row.primaryDisease || '—' }}</span>
          </li>
        </ul>
      </template>
    </div>

    <div class="form-grid">
      <div class="field">
        <label class="label">随访方式</label>
        <div class="seg">
          <button
            v-for="t in TYPES"
            :key="t.value"
            class="seg-item"
            :class="{ 'is-active': form.followupType === t.value }"
            @click="form.followupType = t.value"
          >
            {{ t.label }}
          </button>
        </div>
      </div>
      <div class="field">
        <label class="label">随访时间</label>
        <input v-model="form.followupDate" class="input" type="datetime-local" />
      </div>

      <div class="field span-2">
        <label class="label">内容摘要 <em class="req">*</em></label>
        <textarea
          v-model="form.contentSummary"
          class="textarea"
          placeholder="本次沟通要点：训练时长与频次、遮盖/视觉训练完成情况、用眼反应、复查安排…"
        />
      </div>

      <div class="field">
        <label class="label">训练依从性</label>
        <div class="stars">
          <button
            v-for="n in 5"
            :key="n"
            class="star"
            :class="{ 'is-on': n <= form.complianceScore }"
            :title="`${n} 分`"
            @click="form.complianceScore = n"
          >
            {{ n }}
          </button>
        </div>
      </div>
      <div class="field">
        <label class="label">训练完成度</label>
        <select v-model="form.completionRate" class="input">
          <option v-for="r in RATES" :key="r" :value="r">{{ r }}%</option>
        </select>
      </div>
      <div class="field">
        <label class="label">下次随访</label>
        <input v-model="form.nextFollowupDate" class="input" type="date" />
      </div>

      <div class="span-2">
        <label class="switch-row">
          <input v-model="form.isAbnormal" type="checkbox" :true-value="1" :false-value="0" />
          <span class="switch" />
          <span class="switch-text">
            <strong>标记为异常随访</strong>
            <em>出现视力骤降、眼压异常、训练中断或明显不适时打开，会自动生成预警</em>
          </span>
        </label>
      </div>

      <div class="field span-2">
        <label class="label">备注</label>
        <input v-model="form.remark" class="input" placeholder="选填" />
      </div>
    </div>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="disabled" @click="submit">
        {{ busy ? '提交中…' : '保存随访' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.req {
  color: var(--crisis);
  font-style: normal;
}
.picked {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}
.picked .cell-main {
  flex: 1;
}
.options {
  list-style: none;
  margin: 4px 0 0;
  padding: 4px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  max-height: 190px;
  overflow-y: auto;
}
.option {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 7px;
  border-radius: 7px;
  cursor: pointer;
}
.option:hover {
  background: var(--surface-2);
}
.option-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--ink);
}
.option-sub {
  font-size: 11.5px;
  color: var(--muted-2);
}
.stars {
  display: flex;
  gap: 4px;
}
.star {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  border: 1px solid var(--line);
  background: var(--surface);
  font-size: 13px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.star.is-on {
  background: var(--primary-soft);
  border-color: var(--primary-soft-2);
  color: var(--primary-ink);
  font-weight: 600;
}
.switch-row {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 10px 11px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  cursor: pointer;
}
.switch-row input {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}
.switch {
  position: relative;
  width: 34px;
  height: 20px;
  border-radius: 99px;
  background: #d8d6cc;
  flex: none;
  margin-top: 1px;
  transition: background 0.18s ease;
}
.switch::after {
  content: '';
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 99px;
  background: #fff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.2);
  transition: transform 0.18s ease;
}
.switch-row input:checked + .switch {
  background: var(--crisis);
}
.switch-row input:checked + .switch::after {
  transform: translateX(14px);
}
.switch-text {
  display: flex;
  flex-direction: column;
  line-height: 1.45;
}
.switch-text strong {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink-2);
}
.switch-text em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--muted-2);
}
</style>
