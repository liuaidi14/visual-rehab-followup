<script setup>
import { onMounted, ref } from 'vue'
import AppIcon from '../AppIcon.vue'
import Pager from '../Pager.vue'
import { kbApi } from '../../lib/api'
import { toast } from '../../stores/toast'
import { fmtDateTime, sourceName } from '../../lib/format'

const gaps = ref(null)
const logs = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const pages = ref(0)
const loading = ref(false)
const hitFilter = ref('')

const REFUSE_TEXT = {
  below_threshold: '低于相似度阈值',
  none: '未召回候选',
  no_vector: '向量库不可用',
}

const HIT_OPTIONS = [
  { value: '', label: '全部结果' },
  { value: 1, label: '命中并生成' },
  { value: 0, label: '拒答（知识盲区）' },
]

async function loadGaps() {
  try {
    gaps.value = await kbApi.gaps({ topN: 15 })
  } catch (e) {
    toast.error(e.message || '汇总加载失败')
  }
}

async function loadLogs() {
  loading.value = true
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value }
    if (hitFilter.value !== '') params.hit = Number(hitFilter.value)
    const data = await kbApi.logs(params)
    logs.value = data?.list || []
    total.value = Number(data?.total || 0)
    pages.value = Number(data?.pages || 0)
  } catch (e) {
    toast.error(e.message || '日志加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  pageNum.value = 1
  loadLogs()
}

function goTo(p) {
  pageNum.value = p
  loadLogs()
}

function changeSize(s) {
  pageSize.value = s
  pageNum.value = 1
  loadLogs()
}

function pct(v) {
  if (v == null) return '—'
  return `${Math.round(Number(v) * 100)}%`
}

function refresh() {
  loadGaps()
  search()
}

onMounted(refresh)
</script>

<template>
  <div class="panel">
    <div class="ops-head">
      <p class="ops-note">
        <AppIcon name="info" :size="14" />
        每次 RAG 问答都会写一条检索日志（命中/拒答、候选与分数、改写、各阶段耗时）。高频拒答 = 知识盲区，用来指导下一批语料补充；
        用户点踩的回答也会汇总在这里。
      </p>
      <button class="btn btn-ghost btn-sm" @click="refresh">
        <AppIcon name="refresh" :size="14" />
        刷新
      </button>
    </div>

    <div v-if="gaps" class="stat-row">
      <div class="stat-card">
        <span class="stat-num">{{ gaps.windowLogs ?? 0 }}</span>
        <span class="stat-label">近 2000 条检索日志</span>
      </div>
      <div class="stat-card">
        <span class="stat-num">{{ pct(gaps.hitRate) }}</span>
        <span class="stat-label">知识库命中率</span>
      </div>
      <div class="stat-card">
        <span class="stat-num">{{ gaps.refuseCount ?? 0 }}</span>
        <span class="stat-label">拒答次数（盲区候选）</span>
      </div>
      <div class="stat-card">
        <span class="stat-num">{{ gaps.feedbackTotal ?? 0 }}</span>
        <span class="stat-label">反馈总数（有帮助 {{ gaps.feedbackGood ?? 0 }}）</span>
      </div>
    </div>

    <div class="ops-grid">
      <section class="ops-box">
        <h4>知识盲区 Top 拒答</h4>
        <div v-if="gaps?.gaps?.length" class="gap-list">
          <div v-for="(g, i) in gaps.gaps" :key="i" class="gap-item">
            <span class="gap-rank">{{ i + 1 }}</span>
            <div class="gap-main">
              <p class="gap-q">{{ g.query }}</p>
              <p class="gap-meta">
                拒答 {{ g.count }} 次 · {{ REFUSE_TEXT[g.reason] || g.reason || '—' }} · 最高分 {{ g.topScore ?? '—' }} · 最近 {{ g.lastTime }}
              </p>
            </div>
          </div>
        </div>
        <div v-else class="ops-empty">暂无拒答记录：要么还没人在 RAG 模式下提问，要么知识库覆盖足够</div>
      </section>

      <section class="ops-box">
        <h4>最近点踩反馈</h4>
        <div v-if="gaps?.negativeFeedback?.length" class="gap-list">
          <div v-for="f in gaps.negativeFeedback" :key="f.id" class="gap-item">
            <div class="gap-main">
              <p class="gap-q">消息 #{{ f.messageId }}<span v-if="f.tags" class="badge badge-amber">{{ f.tags }}</span></p>
              <p class="gap-meta">{{ f.remark || '未填写原因' }} · {{ fmtDateTime(f.createTime) }}</p>
            </div>
          </div>
        </div>
        <div v-else class="ops-empty">暂无点踩反馈</div>
      </section>
    </div>

    <div class="log-head">
      <h4>检索日志</h4>
      <select v-model="hitFilter" class="select" style="width: 170px" @change="search">
        <option v-for="o in HIT_OPTIONS" :key="String(o.value)" :value="o.value">{{ o.label }}</option>
      </select>
      <span class="grow" />
      <span class="total-text">共 {{ total }} 条</span>
    </div>

    <div class="log-list">
      <div v-if="loading" class="ops-empty">加载中…</div>
      <template v-else>
        <article v-for="l in logs" :key="l.id" class="log-card">
          <div class="log-top">
            <span class="badge" :class="Number(l.hit) === 1 ? 'badge-teal' : 'badge-amber'">
              {{ Number(l.hit) === 1 ? '命中' : '拒答' }}
            </span>
            <span class="badge badge-outline">{{ l.mode || '—' }}</span>
            <span class="log-query">{{ l.queryText }}</span>
            <span class="log-time">{{ fmtDateTime(l.createTime) }}</span>
          </div>
          <div class="log-meta">
            <span>最终分 {{ l.finalTopScore ?? '—' }}</span>
            <span>向量最高分 {{ l.denseTopScore ?? '—' }}</span>
            <span v-if="l.refuseReason">原因：{{ REFUSE_TEXT[l.refuseReason] || l.refuseReason }}</span>
            <span>检索 {{ l.retrieveMs ?? 0 }}ms</span>
            <span v-if="l.rewriteMs">改写 {{ l.rewriteMs }}ms</span>
            <span v-if="l.rerankMs">重排 {{ l.rerankMs }}ms</span>
            <span>总计 {{ l.totalMs ?? 0 }}ms</span>
          </div>
          <p v-if="l.rewrittenJson" class="log-extra">改写查询：{{ l.rewrittenJson }}</p>
          <p v-if="l.candidatesJson" class="log-extra">候选：{{ l.candidatesJson }}</p>
        </article>
        <div v-if="!logs.length" class="ops-empty">暂无检索日志：在 AI 助手页提问（或调 /ai/kb/search）后产生</div>
      </template>
    </div>

    <Pager
      v-if="total > 0"
      :page-num="pageNum"
      :pages="pages"
      :total="total"
      :page-size="pageSize"
      @change="goTo"
      @size="changeSize"
    />
  </div>
</template>

<style scoped>
.ops-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px 0;
}
.ops-note {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
  padding: 9px 11px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  flex: 1;
}
.stat-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 8px;
  padding: 12px 14px 0;
}
.stat-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 11px 13px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}
.stat-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--ink);
}
.stat-label {
  font-size: 11px;
  color: var(--muted);
}
.ops-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 10px;
  padding: 12px 14px 0;
}
.ops-box {
  border: 1px solid var(--line);
  border-radius: 11px;
  padding: 11px 13px;
  background: var(--surface);
}
.ops-box h4 {
  margin: 0 0 8px;
  font-size: 12.5px;
  color: var(--ink);
}
.gap-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.gap-item {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 7px 8px;
  border-radius: 8px;
  background: var(--surface-2);
}
.gap-rank {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--primary-soft);
  color: var(--primary-ink);
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.gap-q {
  font-size: 12.5px;
  color: var(--ink);
  line-height: 1.5;
}
.gap-meta {
  margin-top: 3px;
  font-size: 11px;
  color: var(--muted);
  line-height: 1.5;
}
.ops-empty {
  font-size: 12px;
  color: var(--muted);
  padding: 10px 0;
}
.log-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px 0;
}
.log-head h4 {
  margin: 0;
  font-size: 12.5px;
  color: var(--ink);
}
.total-text {
  font-size: 11.5px;
  color: var(--muted);
}
.log-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 14px;
}
.log-card {
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}
.log-top {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.log-query {
  flex: 1;
  min-width: 160px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}
.log-time {
  font-size: 11px;
  color: var(--muted-2);
}
.log-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 12px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--muted);
}
.log-extra {
  margin-top: 5px;
  font-size: 11px;
  color: var(--ink-2);
  word-break: break-all;
  background: var(--surface-2);
  border-radius: 6px;
  padding: 5px 7px;
}
</style>
