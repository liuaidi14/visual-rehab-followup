<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '../../components/AppIcon.vue'
import { portalApi } from '../../lib/api'
import { toast } from '../../stores/toast'
import { displayName, session } from '../../stores/session'
import { fmtDate } from '../../lib/format'

const router = useRouter()

const loading = ref(true)
const overview = ref(null)
const error = ref('')

const form = ref({ training: null, wear: null, outdoor: null, note: '' })
const submitting = ref(false)
const doneTip = ref('')

// 三项对应三条康复主线：训练依从（全部病种）、遮盖/戴镜（弱视、近视）、户外（近视防控）
const TRAININGS = [
  { v: 1, label: '按量完成' },
  { v: 2, label: '完成一部分' },
  { v: 3, label: '基本没做' },
]
const WEARS = [
  { v: 1, label: '全程按要求' },
  { v: 2, label: '基本做到' },
  { v: 3, label: '大部分没做到' },
]
const OUTDOORS = [
  { v: 1, label: '2 小时以上' },
  { v: 2, label: '1-2 小时' },
  { v: 3, label: '不足 1 小时' },
]

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const name = computed(() => overview.value?.realName || displayName(session.user))

const followup = computed(() => {
  const o = overview.value
  if (!o || !o.nextFollowupDate) return null
  const d = Number(o.daysToFollowup ?? 0)
  let text = ''
  let tone = 'normal'
  if (d < 0) {
    text = `已逾期 ${Math.abs(d)} 天，顾问会尽快联系你`
    tone = 'late'
  } else if (d === 0) {
    text = '就是今天'
    tone = 'today'
  } else {
    text = `还有 ${d} 天`
  }
  return { date: o.nextFollowupDate, text, tone, consultant: o.consultantName }
})

const lastScale = computed(() => {
  const o = overview.value
  if (!o || !o.lastScaleName) return null
  return {
    name: o.lastScaleName,
    score: o.lastScore,
    level: o.lastLevel,
    date: o.lastAssessDate,
  }
})

/** 分级文案随量表走：情绪量表是「正常/中度/重度」，依从性量表是「依从性好/依从性差」，两套都要认 */
function scaleLevelTone(level) {
  const text = level || ''
  const negative = ['差', '严重', '重度', '中度'].some((w) => text.includes(w))
  return negative ? 'badge-amber' : 'badge-teal'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    overview.value = await portalApi.overview()
  } catch (e) {
    error.value = e.message || '加载失败'
  } finally {
    loading.value = false
  }
}

async function submitCheckin() {
  if (!form.value.training && !form.value.wear && !form.value.outdoor && !form.value.note.trim()) {
    toast.error('至少选一项再提交')
    return
  }
  submitting.value = true
  try {
    const msg = await portalApi.checkin({
      training: form.value.training || null,
      wear: form.value.wear || null,
      outdoor: form.value.outdoor || null,
      note: form.value.note.trim() || null,
    })
    doneTip.value = msg
    toast.success('已记录')
    await load()
  } catch (e) {
    toast.error(e.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

function goChat() {
  router.push('/assistant')
}

onMounted(load)
</script>

<template>
  <div class="home">
    <header class="hello">
      <div>
        <p class="hello-sub">{{ greeting }}</p>
        <h1 class="hello-name">{{ name }}</h1>
      </div>
      <div class="avatar">{{ (name || '·').slice(-1) }}</div>
    </header>

    <div v-if="loading" class="stack">
      <div class="skeleton" style="height: 96px; border-radius: 18px" />
      <div class="skeleton" style="height: 220px; border-radius: 18px" />
    </div>

    <div v-else-if="error" class="empty">
      <div class="empty-mark"><AppIcon name="alert" :size="20" /></div>
      <p class="empty-title">没能加载你的档案</p>
      <p class="empty-desc">{{ error }}</p>
      <button class="btn btn-ghost btn-sm" @click="load">重新加载</button>
    </div>

    <template v-else>
      <!-- 下次随访 -->
      <section class="next" :class="`tone-${followup?.tone || 'normal'}`">
        <div class="next-top">
          <span class="next-label">下次随访</span>
          <span v-if="followup" class="next-badge">{{ followup.text }}</span>
          <span v-else class="next-badge">顾问暂未安排</span>
        </div>
        <p class="next-date">{{ followup ? fmtDate(followup.date) : '—' }}</p>
        <p class="next-foot">
          <template v-if="followup?.consultant">
            随访顾问 {{ followup.consultant }}
          </template>
          <template v-else>有需要可以随时和顾问说</template>
        </p>
      </section>

      <!-- 今日训练打卡 -->
      <section class="card checkin">
        <div class="card-head">
          <h2>今天训练打卡</h2>
          <span v-if="overview?.checkedInToday" class="badge badge-teal">
            <AppIcon name="check" :size="12" />
            已记录
          </span>
        </div>

        <template v-if="overview?.checkedInToday">
          <p class="done-tip">{{ doneTip || '今天已经打过卡了，明天再来记一次。' }}</p>
          <p class="hint">连续记录能帮医生判断训练方案要不要调整。</p>
        </template>

        <template v-else>
          <div class="q">
            <span class="q-label">训练</span>
            <div class="opts">
              <button
                v-for="t in TRAININGS"
                :key="t.v"
                class="opt"
                :class="{ 'is-on': form.training === t.v }"
                @click="form.training = t.v"
              >
                {{ t.label }}
              </button>
            </div>
          </div>

          <div class="q">
            <span class="q-label">遮盖 / 戴镜</span>
            <div class="opts">
              <button
                v-for="w in WEARS"
                :key="w.v"
                class="opt"
                :class="{ 'is-on': form.wear === w.v }"
                @click="form.wear = w.v"
              >
                {{ w.label }}
              </button>
            </div>
          </div>

          <div class="q">
            <span class="q-label">户外</span>
            <div class="opts">
              <button
                v-for="o in OUTDOORS"
                :key="o.v"
                class="opt"
                :class="{ 'is-on': form.outdoor === o.v }"
                @click="form.outdoor = o.v"
              >
                {{ o.label }}
              </button>
            </div>
          </div>

          <textarea
            v-model="form.note"
            class="textarea"
            rows="2"
            maxlength="120"
            placeholder="想补充的话（可不填，例如孩子今天不肯戴眼罩）"
          />

          <button class="btn btn-primary btn-block" :disabled="submitting" @click="submitCheckin">
            {{ submitting ? '提交中…' : '记下今天' }}
          </button>
        </template>
      </section>

      <!-- 快捷入口 -->
      <section class="quick">
        <button class="quick-item" @click="goChat">
          <span class="quick-ico teal"><AppIcon name="chat" :size="18" /></span>
          <span class="quick-text">
            <strong>问康复助手</strong>
            <em>训练上的疑问随时问</em>
          </span>
          <AppIcon name="chevronRight" :size="15" />
        </button>
        <button class="quick-item" @click="router.push('/m/scales')">
          <span class="quick-ico amber"><AppIcon name="clipboard" :size="18" /></span>
          <span class="quick-text">
            <strong>依从性自评</strong>
            <em>看看训练跟得怎么样</em>
          </span>
          <AppIcon name="chevronRight" :size="15" />
        </button>
      </section>

      <!-- 最近自评 -->
      <section v-if="lastScale" class="card last">
        <div class="card-head">
          <h2>最近一次自评</h2>
          <span class="hint">{{ fmtDate(lastScale.date) }}</span>
        </div>
        <div class="last-row">
          <div class="last-score">
            <strong>{{ lastScale.score }}</strong>
            <span>分</span>
          </div>
          <div class="last-meta">
            <p class="last-name">{{ lastScale.name }}</p>
            <span class="badge" :class="scaleLevelTone(lastScale.level)">{{ lastScale.level || '未分级' }}</span>
          </div>
        </div>
      </section>

      <p class="foot-note">这里只有你和你的随访团队能看到</p>
    </template>
  </div>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.hello {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 2px 2px 4px;
}
.hello-sub {
  font-size: 12.5px;
  color: var(--muted);
  letter-spacing: 0.08em;
}
.hello-name {
  font-family: var(--font-display);
  font-size: 26px;
  line-height: 1.25;
  letter-spacing: 0.02em;
}
.avatar {
  width: 42px;
  height: 42px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: var(--primary-soft);
  color: var(--primary-ink);
  font-family: var(--font-display);
  font-size: 18px;
  border: 1px solid var(--primary-soft-2);
}

.next {
  border-radius: var(--radius-lg);
  padding: 16px 18px 14px;
  background: linear-gradient(135deg, #0f766e, #0b5f58);
  color: #f3fbf8;
  box-shadow: var(--shadow-md);
}
.next.tone-late {
  background: linear-gradient(135deg, #a9503f, #8d3d30);
}
.next.tone-today {
  background: linear-gradient(135deg, #b07a1f, #96651a);
}
.next-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.next-label {
  font-size: 12.5px;
  letter-spacing: 0.1em;
  opacity: 0.82;
}
.next-badge {
  font-size: 11.5px;
  padding: 2px 9px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
  white-space: nowrap;
}
.next-date {
  margin-top: 6px;
  font-family: var(--font-display);
  font-size: 27px;
  letter-spacing: 0.02em;
}
.next-foot {
  margin-top: 2px;
  font-size: 12.5px;
  opacity: 0.8;
}

.card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  padding: 15px 16px 16px;
  box-shadow: var(--shadow-xs);
}
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
}
.card-head h2 {
  font-size: 14.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.q {
  margin-bottom: 11px;
}
.q-label {
  display: block;
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 5px;
  letter-spacing: 0.06em;
}
.opts {
  display: flex;
  gap: 5px;
}
.opt {
  flex: 1;
  padding: 7px 2px;
  font-size: 11.5px;
  font-family: inherit;
  color: var(--ink-2);
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 9px;
  cursor: pointer;
  transition: all 0.14s ease;
  white-space: nowrap;
}
.opt:hover {
  border-color: var(--primary-soft-2);
}
.opt.is-on {
  background: var(--primary-soft);
  border-color: var(--primary);
  color: var(--primary-ink);
  font-weight: 600;
}

.checkin .textarea {
  margin-bottom: 10px;
}
.done-tip {
  font-size: 13.5px;
  color: var(--ink-2);
  margin-bottom: 4px;
}

.quick {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.quick-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 12px 12px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  color: var(--muted);
  box-shadow: var(--shadow-xs);
  transition: border-color 0.14s ease, transform 0.14s ease;
}
.quick-item:hover {
  border-color: var(--primary-soft-2);
  transform: translateY(-1px);
}
.quick-ico {
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}
.quick-ico.teal {
  background: var(--primary-soft);
  color: var(--primary-ink);
}
.quick-ico.amber {
  background: var(--warn-soft);
  color: var(--warn);
}
.quick-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}
.quick-text strong {
  font-size: 13px;
  color: var(--ink);
  font-weight: 600;
}
.quick-text em {
  font-style: normal;
  font-size: 11px;
  color: var(--muted-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.last-row {
  display: flex;
  align-items: center;
  gap: 16px;
}
.last-score {
  display: flex;
  align-items: baseline;
  gap: 3px;
  color: var(--primary-ink);
}
.last-score strong {
  font-family: var(--font-display);
  font-size: 32px;
  line-height: 1;
}
.last-score span {
  font-size: 12px;
  color: var(--muted);
}
.last-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.last-name {
  font-size: 13px;
  color: var(--ink-2);
}

.foot-note {
  text-align: center;
  font-size: 11.5px;
  color: var(--muted-2);
  padding: 4px 0 2px;
}
</style>
