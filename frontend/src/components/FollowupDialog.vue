<script setup>
import { computed, reactive, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import AppIcon from './AppIcon.vue'
import { followupApi } from '../lib/api'
import { toast } from '../stores/toast'

const props = defineProps({
  open: { type: Boolean, default: false },
  patient: { type: Object, default: null },
})
const emit = defineEmits(['close', 'saved'])

const TYPES = [
  { value: 1, label: '微信' },
  { value: 2, label: '电话' },
  { value: 3, label: '现场' },
]

const RATES = [100, 75, 50, 25, 0]

const busy = ref(false)
const error = ref('')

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

function nowLocalInput() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}`
}

function reset() {
  form.followupType = 2
  form.followupDate = nowLocalInput()
  form.contentSummary = ''
  form.complianceScore = 3
  form.completionRate = 100
  form.isAbnormal = 0
  form.nextFollowupDate = ''
  form.remark = ''
  error.value = ''
  busy.value = false
}

watch(
  () => props.open,
  (open) => {
    if (open) reset()
  }
)

const today = new Date().toISOString().slice(0, 10)

const abnormalHint = computed(() =>
  form.isAbnormal
    ? '将自动生成一条异常预警，并推送给责任顾问与管理员'
    : '如出现视力骤降、眼压异常、训练中断或明显不适，请打开此开关'
)

async function submit() {
  if (!props.patient?.id) {
    error.value = '缺少患者信息'
    return
  }
  if (!form.contentSummary.trim()) {
    error.value = '请填写本次随访内容摘要'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await followupApi.create({
      patientId: props.patient.id,
      followupType: form.followupType,
      followupDate: form.followupDate ? `${form.followupDate}:00` : null,
      contentSummary: form.contentSummary.trim(),
      complianceScore: form.complianceScore,
      completionRate: form.completionRate,
      isAbnormal: form.isAbnormal,
      nextFollowupDate: form.nextFollowupDate || null,
      remark: form.remark.trim() || null,
    })
    toast.success('随访记录已保存')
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
    :desc="patient ? `${patient.realName} · 本次随访结果会联动患者状态与随访计划` : ''"
    width="520px"
    @close="emit('close')"
  >
    <div class="form-grid">
      <div class="field span-2">
        <label class="label">随访方式</label>
        <div class="seg">
          <button
            v-for="type in TYPES"
            :key="type.value"
            type="button"
            class="seg-item"
            :class="{ 'is-on': form.followupType === type.value }"
            @click="form.followupType = type.value"
          >
            {{ type.label }}
          </button>
        </div>
      </div>

      <div class="field">
        <label class="label">随访时间</label>
        <input v-model="form.followupDate" type="datetime-local" class="input" />
      </div>

      <div class="field">
        <label class="label">训练完成度</label>
        <select v-model="form.completionRate" class="input">
          <option v-for="r in RATES" :key="r" :value="r">{{ r }}%</option>
        </select>
      </div>

      <div class="field">
        <label class="label">下次随访日期</label>
        <input v-model="form.nextFollowupDate" type="date" class="input" :min="today" />
      </div>

      <div class="field span-2">
        <label class="label">随访内容摘要</label>
        <textarea
          v-model="form.contentSummary"
          class="textarea"
          placeholder="记录训练执行情况、视力/用眼反应、复查结果、家长配合度..."
          maxlength="500"
        />
        <span class="hint">{{ form.contentSummary.length }}/500</span>
      </div>

      <div class="field span-2">
        <label class="label">训练依从性（1 差 — 5 好）</label>
        <div class="score">
          <button
            v-for="n in 5"
            :key="n"
            type="button"
            class="score-item"
            :class="{ 'is-on': form.complianceScore === n }"
            @click="form.complianceScore = n"
          >
            {{ n }}
          </button>
        </div>
      </div>

      <div class="field span-2">
        <label class="switch-row">
          <span class="switch" :class="{ 'is-on': form.isAbnormal }">
            <input
              v-model="form.isAbnormal"
              type="checkbox"
              class="sr-only"
              :true-value="1"
              :false-value="0"
            />
            <span class="knob" />
          </span>
          <span class="switch-text">
            <span class="switch-title">本次随访发现异常</span>
            <span class="switch-desc" :class="{ 'is-warn': form.isAbnormal }">{{ abnormalHint }}</span>
          </span>
        </label>
      </div>

      <div class="field span-2">
        <label class="label">备注</label>
        <input v-model="form.remark" class="input" placeholder="选填" maxlength="200" />
      </div>
    </div>

    <p v-if="error" class="form-error">
      <AppIcon name="alert" :size="14" />
      {{ error }}
    </p>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="busy" @click="submit">
        <AppIcon v-if="busy" name="refresh" :size="15" class="spin" />
        保存随访
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 15px;
}
.span-2 {
  grid-column: span 2;
}

.seg {
  display: flex;
  gap: 4px;
  padding: 3px;
  background: var(--surface-3);
  border-radius: 10px;
}
.seg-item {
  flex: 1;
  height: 30px;
  border-radius: 7px;
  font-size: 12.5px;
  color: var(--muted);
  transition: all 0.15s ease;
}
.seg-item.is-on {
  background: var(--surface);
  color: var(--primary-ink);
  font-weight: 500;
  box-shadow: var(--shadow-xs);
}

.score {
  display: flex;
  gap: 6px;
}
.score-item {
  width: 38px;
  height: 34px;
  border-radius: 8px;
  border: 1px solid var(--line);
  background: var(--surface);
  font-size: 13px;
  color: var(--muted);
  transition: all 0.15s ease;
}
.score-item:hover {
  border-color: var(--primary-soft-2);
}
.score-item.is-on {
  background: var(--primary);
  border-color: var(--primary);
  color: #fff;
  font-weight: 600;
}

.switch-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  cursor: pointer;
}
.switch {
  position: relative;
  width: 36px;
  height: 20px;
  border-radius: 99px;
  background: #d8d6cc;
  transition: background 0.18s ease;
  flex: none;
  margin-top: 2px;
}
.switch.is-on {
  background: var(--crisis);
}
.knob {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 99px;
  background: #fff;
  transition: transform 0.18s ease;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.15);
}
.switch.is-on .knob {
  transform: translateX(16px);
}
.switch-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.switch-title {
  font-size: 13px;
  font-weight: 500;
  color: var(--ink);
}
.switch-desc {
  font-size: 11.5px;
  color: var(--muted-2);
  line-height: 1.5;
}
.switch-desc.is-warn {
  color: var(--crisis);
}

.form-error {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 14px;
  font-size: 12.5px;
  color: var(--crisis);
  background: var(--crisis-soft);
  border: 1px solid var(--crisis-line);
  padding: 8px 10px;
  border-radius: 8px;
}
</style>
