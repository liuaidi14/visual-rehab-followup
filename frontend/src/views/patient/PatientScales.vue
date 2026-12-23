<script setup>
import { computed, onMounted, ref } from 'vue'
import AppIcon from '../../components/AppIcon.vue'
import { portalApi } from '../../lib/api'
import { toast } from '../../stores/toast'
import { fmtDate, scaleTypeName } from '../../lib/format'

const loading = ref(true)
const error = ref('')
const scales = ref([])
const history = ref([])
const historyTotal = ref(0)

/** 答题态 */
const active = ref(null)
const questions = ref([])
const answers = ref([])
const step = ref(0)
const submitting = ref(false)
const result = ref(null)

const OPTIONS = [
  { score: 0, label: '完全没有' },
  { score: 1, label: '有几天' },
  { score: 2, label: '一半以上天数' },
  { score: 3, label: '几乎每天' },
]

const current = computed(() => questions.value[step.value] || null)
const progress = computed(() =>
  questions.value.length ? Math.round(((step.value + 1) / questions.value.length) * 100) : 0
)
const totalScore = computed(() => answers.value.reduce((s, v) => s + (v || 0), 0))

function parseQuestions(json) {
  try {
    const arr = JSON.parse(json || '[]')
    return Array.isArray(arr) ? arr.map((q) => (typeof q === 'string' ? q : q.q || q.title || '')) : []
  } catch {
    return []
  }
}

/** 量表结果是「正常 / 轻度 / 中度 / 重度」这类文本，不能直接喂给按数字分级的工具函数 */
function levelClass(level) {
  const text = String(level || '')
  if (text.includes('重度') || text.includes('严重')) return 'badge-red'
  if (text.includes('中度')) return 'badge-amber'
  if (text.includes('轻度')) return 'badge-blue'
  return 'badge-teal'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [list, page] = await Promise.all([
      portalApi.scales(),
      portalApi.scaleRecords({ pageNum: 1, pageSize: 20 }),
    ])
    scales.value = list || []
    history.value = page?.list || []
    historyTotal.value = Number(page?.total || 0)
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}

function start(scale) {
  const qs = parseQuestions(scale.questionJson)
  if (!qs.length) {
    toast.error('这份量表还没有配置题目')
    return
  }
  active.value = scale
  questions.value = qs
  answers.value = new Array(qs.length).fill(null)
  step.value = 0
  result.value = null
}

function pick(score) {
  answers.value[step.value] = score
  if (step.value < questions.value.length - 1) {
    setTimeout(() => {
      step.value += 1
    }, 120)
  }
}

function back() {
  if (step.value > 0) step.value -= 1
}

function closeSheet() {
  active.value = null
  result.value = null
}

async function submit() {
  if (answers.value.some((v) => v === null)) {
    toast.error('还有题目没作答')
    return
  }
  submitting.value = true
  try {
    await portalApi.submitScale(active.value.id, answers.value)
    result.value = {
      score: totalScore.value,
      scaleName: active.value.scaleName,
    }
    await load()
    toast.success('自评已提交')
  } catch (e) {
    toast.error(e.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="scales">
    <header class="head">
      <h1>自评量表</h1>
      <p class="sub">几分钟，看看这阵子的自己</p>
    </header>

    <div v-if="loading" class="stack">
      <div class="skeleton" style="height: 84px; border-radius: 14px" />
      <div class="skeleton" style="height: 84px; border-radius: 14px" />
    </div>

    <div v-else-if="error" class="empty">
      <div class="empty-mark"><AppIcon name="alert" :size="20" /></div>
      <p class="empty-title">加载失败</p>
      <p class="empty-desc">{{ error }}</p>
      <button class="btn btn-ghost btn-sm" @click="load">重试</button>
    </div>

    <template v-else>
      <section class="list">
        <button v-for="s in scales" :key="s.id" class="scale-card" @click="start(s)">
          <span class="scale-ico"><AppIcon name="clipboard" :size="18" /></span>
          <span class="scale-main">
            <strong>{{ s.scaleName }}</strong>
            <em>{{ scaleTypeName(s.scaleType) }} · {{ parseQuestions(s.questionJson).length }} 题</em>
          </span>
          <span class="scale-go">开始<AppIcon name="chevronRight" :size="14" /></span>
        </button>
        <p v-if="!scales.length" class="hint" style="text-align: center; padding: 12px 0">
          暂无可用量表，顾问配置后会出现在这里
        </p>
      </section>

      <section class="block">
        <div class="block-head">
          <h2 class="block-title">我的自评</h2>
          <span v-if="historyTotal" class="hint">共 {{ historyTotal }} 次</span>
        </div>

        <div v-if="!history.length" class="empty">
          <div class="empty-mark"><AppIcon name="activity" :size="20" /></div>
          <p class="empty-title">还没做过自评</p>
          <p class="empty-desc">做一次，顾问就能看到你的近况</p>
        </div>

        <div v-else class="hist">
          <div v-for="h in history" :key="h.id" class="hist-item">
            <div class="hist-left">
              <strong>{{ h.scaleName || '量表' }}</strong>
              <span>{{ fmtDate(h.assessDate) }}</span>
            </div>
            <div class="hist-right">
              <span class="hist-score">{{ h.totalScore }} 分</span>
              <span class="badge" :class="levelClass(h.resultLevel)">{{ h.resultLevel || '—' }}</span>
            </div>
          </div>
        </div>
      </section>
    </template>

    <!-- 答题层 -->
    <div v-if="active" class="sheet">
      <div class="sheet-head">
        <button class="icon-btn" @click="closeSheet"><AppIcon name="close" :size="18" /></button>
        <div class="sheet-progress">
          <div class="bar"><span :style="{ width: `${progress}%` }" /></div>
          <span class="sheet-count">{{ step + 1 }} / {{ questions.length }}</span>
        </div>
      </div>

      <!-- 结果 -->
      <div v-if="result" class="result">
        <p class="result-name">{{ result.scaleName }}</p>
        <div class="result-score">
          <strong>{{ result.score }}</strong>
          <span>分</span>
        </div>
        <p class="result-note">
          结果已经同步给你的随访顾问。如果最近很难受，也可以直接和顾问说说。
        </p>
        <button class="btn btn-primary btn-block" @click="closeSheet">知道了</button>
      </div>

      <!-- 题目 -->
      <div v-else-if="current" class="quiz">
        <p class="quiz-index">最近两周，你有多少次</p>
        <h2 class="quiz-q">{{ current }}</h2>
        <div class="quiz-opts">
          <button
            v-for="o in OPTIONS"
            :key="o.score"
            class="quiz-opt"
            :class="{ 'is-on': answers[step] === o.score }"
            @click="pick(o.score)"
          >
            <span class="quiz-dot" />
            {{ o.label }}
          </button>
        </div>
        <div class="quiz-foot">
          <button class="btn btn-ghost btn-sm" :disabled="step === 0" @click="back">上一题</button>
          <button
            v-if="answers.every((v) => v !== null)"
            class="btn btn-primary btn-sm"
            :disabled="submitting"
            @click="submit"
          >
            {{ submitting ? '提交中…' : '提交自评' }}
          </button>
          <span v-else class="hint">已答 {{ answers.filter((v) => v !== null).length }} / {{ questions.length }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.scales {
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
.list {
  display: flex;
  flex-direction: column;
  gap: 9px;
}
.scale-card {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 13px 14px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  box-shadow: var(--shadow-xs);
  transition: border-color 0.14s ease, transform 0.14s ease;
}
.scale-card:hover {
  border-color: var(--primary-soft-2);
  transform: translateY(-1px);
}
.scale-ico {
  width: 36px;
  height: 36px;
  border-radius: 11px;
  display: grid;
  place-items: center;
  background: var(--primary-soft);
  color: var(--primary-ink);
  flex-shrink: 0;
}
.scale-main {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}
.scale-main strong {
  font-size: 13.5px;
  font-weight: 600;
}
.scale-main em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--muted-2);
}
.scale-go {
  display: flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  color: var(--primary);
}

.block {
  display: flex;
  flex-direction: column;
  gap: 9px;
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
.hist {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.hist-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 11px;
}
.hist-left {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.hist-left strong {
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.hist-left span {
  font-size: 11px;
  color: var(--muted-2);
}
.hist-right {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-shrink: 0;
}
.hist-score {
  font-size: 13px;
  font-weight: 600;
  color: var(--primary-ink);
}

/* 答题层 */
.sheet {
  position: fixed;
  inset: 0;
  z-index: 60;
  max-width: 480px;
  margin: 0 auto;
  background: var(--bg);
  display: flex;
  flex-direction: column;
  padding: 14px 18px calc(18px + env(safe-area-inset-bottom));
  animation: sheet-in 0.22s ease;
}
@keyframes sheet-in {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
}
.sheet-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
}
.sheet-progress {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 9px;
}
.bar {
  flex: 1;
  height: 5px;
  background: var(--surface-3);
  border-radius: 999px;
  overflow: hidden;
}
.bar span {
  display: block;
  height: 100%;
  background: var(--primary);
  border-radius: 999px;
  transition: width 0.22s ease;
}
.sheet-count {
  font-size: 11.5px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.quiz {
  display: flex;
  flex-direction: column;
  flex: 1;
}
.quiz-index {
  font-size: 12px;
  color: var(--muted);
  letter-spacing: 0.08em;
}
.quiz-q {
  font-family: var(--font-display);
  font-size: 21px;
  line-height: 1.5;
  margin: 6px 0 20px;
  letter-spacing: 0.02em;
}
.quiz-opts {
  display: flex;
  flex-direction: column;
  gap: 9px;
}
.quiz-opt {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 13px 14px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 13px;
  font-family: inherit;
  font-size: 13.5px;
  color: var(--ink);
  text-align: left;
  cursor: pointer;
  transition: all 0.14s ease;
}
.quiz-opt:hover {
  border-color: var(--primary-soft-2);
}
.quiz-opt.is-on {
  border-color: var(--primary);
  background: var(--primary-soft);
  font-weight: 600;
  color: var(--primary-ink);
}
.quiz-dot {
  width: 15px;
  height: 15px;
  border-radius: 50%;
  border: 1.5px solid var(--line);
  flex-shrink: 0;
}
.quiz-opt.is-on .quiz-dot {
  border-color: var(--primary);
  background: radial-gradient(circle, var(--primary) 0 42%, transparent 46%);
}
.quiz-foot {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-top: 16px;
}

.result {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  text-align: center;
  padding-bottom: 40px;
}
.result-name {
  font-size: 13px;
  color: var(--muted);
  letter-spacing: 0.06em;
}
.result-score {
  display: flex;
  align-items: baseline;
  gap: 4px;
  color: var(--primary-ink);
}
.result-score strong {
  font-family: var(--font-display);
  font-size: 56px;
  line-height: 1;
}
.result-score span {
  font-size: 14px;
  color: var(--muted);
}
.result-note {
  font-size: 13px;
  color: var(--ink-2);
  max-width: 280px;
  line-height: 1.6;
  margin-bottom: 10px;
}
.result .btn-block {
  max-width: 240px;
}
</style>
