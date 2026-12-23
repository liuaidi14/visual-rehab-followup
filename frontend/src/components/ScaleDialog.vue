<script setup>
import { computed, reactive, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import AppIcon from './AppIcon.vue'
import { scaleApi } from '../lib/api'
import { toast } from '../stores/toast'

const props = defineProps({
  open: { type: Boolean, default: false },
  patient: { type: Object, default: null },
})
const emit = defineEmits(['close', 'saved'])

const SCORE_LABELS = ['无', '轻度', '中度', '重度']

const scales = ref([])
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const scaleId = ref('')
const scores = ref([])
const remark = ref('')
const assessDate = ref('')

const currentScale = computed(() => scales.value.find((s) => String(s.id) === String(scaleId.value)))

/** questionJson 形如 [{"q":"遮盖时间没有达到要求"}, ...] */
const questions = computed(() => {
  try {
    const parsed = JSON.parse(currentScale.value?.questionJson || '[]')
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
})

const rules = computed(() => {
  try {
    const parsed = JSON.parse(currentScale.value?.scoreRule || '{}')
    return Array.isArray(parsed?.ranges) ? parsed.ranges : []
  } catch {
    return []
  }
})

const total = computed(() => scores.value.reduce((sum, n) => sum + (Number(n) || 0), 0))

const previewLevel = computed(() => {
  const hit = rules.value.find((r) => total.value >= r.min && total.value <= r.max)
  return hit?.level || ''
})

function nowInput() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}`
}

async function loadScales() {
  loading.value = true
  error.value = ''
  try {
    scales.value = (await scaleApi.list({ onlyEnabled: true })) || []
    if (scales.value.length && !scaleId.value) {
      scaleId.value = scales.value[0].id
    }
  } catch (e) {
    error.value = e.message || '量表加载失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.open,
  (open) => {
    if (!open) return
    scaleId.value = ''
    scores.value = []
    remark.value = ''
    assessDate.value = nowInput()
    error.value = ''
    busy.value = false
    loadScales()
  }
)

watch(questions, (list) => {
  scores.value = list.map(() => 0)
})

async function submit() {
  if (!props.patient?.id) {
    error.value = '缺少患者信息'
    return
  }
  if (!scaleId.value) {
    error.value = '请选择量表'
    return
  }
  if (questions.value.length && scores.value.length !== questions.value.length) {
    error.value = '请完成全部题目'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await scaleApi.submit({
      patientId: props.patient.id,
      scaleId: Number(scaleId.value),
      answerScores: scores.value.map((n) => Number(n) || 0),
      assessDate: assessDate.value ? `${assessDate.value}:00` : null,
      remark: remark.value.trim() || null,
    })
    toast.success(`评测已保存，总分 ${total.value} 分${previewLevel.value ? ` · ${previewLevel.value}` : ''}`)
    emit('saved')
    emit('close')
  } catch (e) {
    error.value = e.message || '提交失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <AppModal
    :open="open"
    title="量表评测"
    :desc="patient ? `${patient.realName || '患者'} · 逐题打分后自动求和分级` : ''"
    width="560px"
    @close="emit('close')"
  >
    <div v-if="error" class="form-error" style="margin-bottom: 12px">{{ error }}</div>

    <div v-if="loading" class="loading-line">
      <AppIcon name="refresh" :size="14" class="spin" />
      正在加载量表…
    </div>

    <template v-else>
      <div class="form-grid" style="margin-bottom: 14px">
        <div class="field">
          <label class="label">量表</label>
          <select v-model="scaleId" class="select">
            <option v-for="s in scales" :key="s.id" :value="s.id">{{ s.scaleName }}</option>
          </select>
        </div>
        <div class="field">
          <label class="label">评测时间</label>
          <input v-model="assessDate" class="input" type="datetime-local" />
        </div>
      </div>

      <div v-if="!scales.length" class="empty" style="padding: 28px 0">
        <div class="empty-title">还没有可用量表</div>
        <div class="empty-desc">请管理员先在系统管理里维护量表定义</div>
      </div>

      <template v-else>
        <div class="q-head">
          <span>题目</span>
          <span class="q-scale">
            <em v-for="(l, i) in SCORE_LABELS" :key="l">{{ i }} {{ l }}</em>
          </span>
        </div>
        <div class="q-list">
          <div v-for="(q, i) in questions" :key="i" class="q-row">
            <span class="q-text">{{ i + 1 }}. {{ q.q || q.question || `第 ${i + 1} 题` }}</span>
            <div class="q-choices">
              <button
                v-for="n in 4"
                :key="n"
                class="q-choice"
                :class="{ 'is-on': scores[i] === n - 1 }"
                :title="SCORE_LABELS[n - 1]"
                @click="scores[i] = n - 1"
              >
                {{ n - 1 }}
              </button>
            </div>
          </div>
        </div>

        <div class="q-sum">
          <span>总分 <strong>{{ total }}</strong> 分</span>
          <span v-if="previewLevel" class="badge badge-teal">{{ previewLevel }}</span>
          <span class="hint">共 {{ questions.length }} 题，按题求和后自动分级</span>
        </div>
      </template>

      <div class="field" style="margin-top: 14px">
        <label class="label">备注</label>
        <input v-model="remark" class="input" placeholder="选填，如本次评测背景" />
      </div>
    </template>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="busy || loading" @click="submit">
        {{ busy ? '提交中…' : '保存评测' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.q-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 7px;
  font-size: 11.5px;
  color: var(--muted);
  border-bottom: 1px solid var(--line-soft);
}
.q-scale {
  display: flex;
  gap: 8px;
  font-style: normal;
}
.q-scale em {
  font-style: normal;
  letter-spacing: 0.02em;
}
.q-list {
  display: flex;
  flex-direction: column;
}
.q-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 4px;
  border-bottom: 1px dashed var(--line-soft);
}
.q-text {
  font-size: 13px;
  color: var(--ink-2);
}
.q-choices {
  display: flex;
  gap: 3px;
  flex: none;
}
.q-choice {
  width: 27px;
  height: 27px;
  border-radius: 7px;
  border: 1px solid var(--line);
  background: var(--surface);
  font-size: 12px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.q-choice:hover {
  border-color: var(--primary-soft-2);
  color: var(--primary-ink);
}
.q-choice.is-on {
  background: var(--primary);
  border-color: var(--primary);
  color: #fff;
  font-weight: 600;
}
.q-sum {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  font-size: 12.5px;
  color: var(--muted);
}
.q-sum strong {
  font-size: 17px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
</style>
