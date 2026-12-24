<script setup>
import { onMounted, reactive, ref } from 'vue'
import AppIcon from '../AppIcon.vue'
import AppModal from '../AppModal.vue'
import Pager from '../Pager.vue'
import { kbApi } from '../../lib/api'
import { toast } from '../../stores/toast'
import { fmtDateTime } from '../../lib/format'

const docs = ref([])
const chunks = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const pages = ref(0)
const loading = ref(false)
const busy = ref(false)
const expanded = ref(null)

const filters = reactive({ docCode: '', vectorStatus: '', enabled: '', keyword: '' })

const importOpen = ref(false)
const importText = ref('')
const importResult = ref(null)

const VECTOR_OPTIONS = [
  { value: '', label: '全部向量状态' },
  { value: 0, label: '未入向量库' },
  { value: 1, label: '已入向量库' },
  { value: 2, label: '待同步' },
]
const ENABLED_OPTIONS = [
  { value: '', label: '全部启停' },
  { value: 1, label: '启用中' },
  { value: 0, label: '已停用' },
]

const VECTOR_TEXT = { 0: '未入向量库', 1: '已入向量库', 2: '待同步' }

async function loadDocs() {
  try {
    docs.value = (await kbApi.docs()) || []
  } catch (e) {
    toast.error(e.message || '文档列表加载失败')
  }
}

async function loadChunks() {
  loading.value = true
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value }
    if (filters.docCode) params.docCode = filters.docCode
    if (filters.vectorStatus !== '') params.vectorStatus = Number(filters.vectorStatus)
    if (filters.enabled !== '') params.enabled = Number(filters.enabled)
    if (filters.keyword.trim()) params.keyword = filters.keyword.trim()
    const data = await kbApi.chunks(params)
    chunks.value = data?.list || []
    total.value = Number(data?.total || 0)
    pages.value = Number(data?.pages || 0)
  } catch (e) {
    toast.error(e.message || '知识块加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  pageNum.value = 1
  loadChunks()
}

function goTo(p) {
  pageNum.value = p
  loadChunks()
}

function changeSize(s) {
  pageSize.value = s
  pageNum.value = 1
  loadChunks()
}

async function refreshAll() {
  await Promise.allSettled([loadDocs(), loadChunks()])
}

async function runReindex() {
  if (!window.confirm('重建索引会清空向量表并重新调用 Embedding 接口（按批调用，可能耗时十几秒），继续？')) return
  busy.value = true
  try {
    const data = await kbApi.reindex()
    toast.success(data?.message || `重建完成，成功 ${data?.embedded ?? 0} 条`)
    importResult.value = data
    await refreshAll()
  } catch (e) {
    toast.error(e.message || '重建失败')
  } finally {
    busy.value = false
  }
}

function openImport() {
  importText.value = ''
  importResult.value = null
  importOpen.value = true
}

async function submitImport() {
  if (!importText.value.trim()) {
    toast.warning('请粘贴 JSONL 内容')
    return
  }
  busy.value = true
  try {
    const data = await kbApi.importJsonl(importText.value)
    importResult.value = data
    toast.success(data?.message || '导入完成')
    importOpen.value = false
    await refreshAll()
  } catch (e) {
    toast.error(e.message || '导入失败')
  } finally {
    busy.value = false
  }
}

async function toggleChunk(row) {
  try {
    await kbApi.toggle(row.id)
    toast.success(Number(row.enabled) === 1 ? '已停用并从向量库移除' : '已启用并同步向量库')
    await loadChunks()
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function removeDoc(doc) {
  if (!window.confirm(`删除文档「${doc.title}」？将级联删除 ${doc.chunkCount || 0} 个知识块及对应向量。`)) return
  try {
    await kbApi.removeDoc(doc.id)
    toast.success('已删除')
    await refreshAll()
  } catch (e) {
    toast.error(e.message || '删除失败')
  }
}

const toggleExpand = (id) => (expanded.value = expanded.value === id ? null : id)

onMounted(refreshAll)
</script>

<template>
  <div class="panel">
    <div class="kb-head">
      <p class="kb-note">
        <AppIcon name="info" :size="14" />
        知识块正文与元数据存在 MySQL（kb_chunks），向量存在 PostgreSQL + pgvector（由 Spring AI PgVectorStore 管理）。
        每个块带来源、阶段、月龄区间、意图与原文依据；检索时走"向量 + 关键词双路 → RRF → 可选改写/重排 → 阈值拒答"。
      </p>
      <div class="kb-actions">
        <button class="btn btn-ghost btn-sm" :disabled="busy" @click="refreshAll">
          <AppIcon name="refresh" :size="14" :class="{ spin: busy }" />
          刷新
        </button>
        <button class="btn btn-ghost btn-sm" :disabled="busy" @click="openImport">
          <AppIcon name="plus" :size="14" />
          导入 JSONL
        </button>
        <button class="btn btn-primary btn-sm" :disabled="busy" @click="runReindex">
          <span v-if="busy" class="spinner" />
          {{ busy ? '处理中' : '重建向量索引' }}
        </button>
      </div>
    </div>

    <div class="doc-row">
      <article v-for="d in docs" :key="d.id" class="doc-card">
        <div class="doc-main">
          <div class="doc-title">{{ d.title }}</div>
          <div class="doc-sub">
            <span class="badge badge-outline">{{ d.docCode }}</span>
            <span>{{ d.chunkCount }} 块</span>
            <span v-if="d.publishDate">· {{ d.publishDate }}</span>
            <span v-if="d.sourceOrg">· {{ d.sourceOrg }}</span>
          </div>
        </div>
        <button class="icon-btn" title="删除文档" :disabled="busy" @click="removeDoc(d)">
          <AppIcon name="trash" :size="14" />
        </button>
      </article>
      <div v-if="!docs.length" class="doc-empty">还没有文档：可点「导入 JSONL」，或在后端启动时自动从 corpus/kb_seed.jsonl 初始化</div>
    </div>

    <div class="toolbar">
      <select v-model="filters.docCode" class="select" style="width: 190px" @change="search">
        <option value="">全部文档</option>
        <option v-for="d in docs" :key="d.docCode" :value="d.docCode">{{ d.docCode }}</option>
      </select>
      <select v-model="filters.vectorStatus" class="select" style="width: 150px" @change="search">
        <option v-for="o in VECTOR_OPTIONS" :key="String(o.value)" :value="o.value">{{ o.label }}</option>
      </select>
      <select v-model="filters.enabled" class="select" style="width: 120px" @change="search">
        <option v-for="o in ENABLED_OPTIONS" :key="String(o.value)" :value="o.value">{{ o.label }}</option>
      </select>
      <label class="search-box">
        <AppIcon name="search" :size="15" />
        <input v-model="filters.keyword" class="input" placeholder="内容 / 标准问 / 编号 / 意图" @keyup.enter="search" />
      </label>
      <button class="btn btn-ghost btn-sm" @click="search">查询</button>
      <span class="grow" />
      <span class="total-text">共 {{ total }} 个知识块</span>
    </div>

    <div class="chunk-list">
      <div v-if="loading">
        <div v-for="n in 4" :key="n" class="chunk-card">
          <div class="skeleton" style="height: 14px; width: 42%" />
          <div class="skeleton" style="height: 34px; margin-top: 8px" />
        </div>
      </div>
      <template v-else>
        <article v-for="c in chunks" :key="c.id" class="chunk-card" :class="{ 'is-off': Number(c.enabled) !== 1 }">
          <div class="chunk-head">
            <span v-if="c.qaCode" class="badge badge-outline">{{ c.qaCode }}</span>
            <span class="chunk-no">#{{ c.chunkNo }}</span>
            <span v-if="c.stage" class="badge">{{ c.stage }}</span>
            <span v-if="c.intent" class="badge badge-outline">{{ c.intent }}</span>
            <span v-if="c.riskHint === '需就医/转诊'" class="badge badge-amber">需就医/转诊</span>
            <span class="badge" :class="Number(c.vectorStatus) === 1 ? 'badge-teal' : 'badge-amber'">
              {{ VECTOR_TEXT[Number(c.vectorStatus)] || '未知' }}
            </span>
            <span class="badge" :class="Number(c.enabled) === 1 ? 'badge-teal' : 'badge-outline'">
              {{ Number(c.enabled) === 1 ? '启用中' : '已停用' }}
            </span>
            <span class="grow" />
            <button class="btn btn-ghost btn-sm" @click="toggleExpand(c.id)">
              {{ expanded === c.id ? '收起' : '展开' }}
            </button>
            <button class="btn btn-ghost btn-sm" @click="toggleChunk(c)">
              {{ Number(c.enabled) === 1 ? '停用' : '启用' }}
            </button>
          </div>
          <p v-if="c.question" class="chunk-q">{{ c.question }}</p>
          <p class="chunk-content" :class="{ 'is-clamp': expanded !== c.id }">{{ c.content }}</p>
          <div v-if="expanded === c.id" class="chunk-more">
            <p v-if="c.evidence"><strong>原文依据：</strong>{{ c.evidence }}</p>
            <p v-if="c.sourceTitle"><strong>来源：</strong>{{ c.sourceTitle }}</p>
            <p v-if="c.ageRange"><strong>月龄段：</strong>{{ c.ageRange }}（{{ c.ageMinMonths }}–{{ c.ageMaxMonths }} 月龄）</p>
            <p v-if="c.diseaseTags"><strong>疾病标签：</strong>{{ c.diseaseTags }}</p>
            <p><strong>更新时间：</strong>{{ fmtDateTime(c.updateTime) }}</p>
          </div>
        </article>
        <div v-if="!chunks.length" class="empty">
          <div class="empty-mark"><AppIcon name="fileText" :size="20" /></div>
          <div class="empty-title">没有匹配的知识块</div>
          <div class="empty-desc">调整筛选条件，或先导入知识库 JSONL</div>
        </div>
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

    <AppModal
      :open="importOpen"
      title="导入知识块 JSONL"
      desc="一行一个 JSON 对象，字段：doc_code/title/chunk_no/chunk_type/qa_code/question/content/evidence/stage/age_min_months/age_max_months/intent/risk_hint/disease_tags/source_title"
      width="720px"
      @close="importOpen = false"
    >
      <label class="field">
        <span class="label">JSONL 内容 <em>*</em></span>
        <textarea
          v-model="importText"
          class="textarea mono"
          rows="12"
          placeholder='{"doc_code":"...","chunk_no":1,"chunk_type":"qa","content":"..."}'
        />
      </label>
      <p class="form-note">
        按 doc_code + chunk_no 幂等更新；内容有变化的块会重新向量化（每批最多 10 条调用 Embedding）。
        未启用向量库时只写 MySQL，之后在 Docker 机器上点「重建向量索引」补向量。
      </p>
      <div v-if="importResult" class="import-result">{{ importResult.message }}｜新增 {{ importResult.created ?? 0 }}，更新 {{ importResult.updated ?? 0 }}，向量化 {{ importResult.embedded ?? 0 }}</div>
      <template #footer>
        <button class="btn btn-ghost" @click="importOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitImport">
          <span v-if="busy" class="spinner" />
          {{ busy ? '导入中' : '开始导入' }}
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.kb-head {
  padding: 12px 16px 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.kb-note {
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
}
.kb-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.doc-row {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 8px;
  padding: 12px 14px 4px;
}
.doc-card {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}
.doc-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.5;
}
.doc-sub {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  margin-top: 5px;
  font-size: 11px;
  color: var(--muted);
}
.doc-empty {
  grid-column: 1 / -1;
  font-size: 12px;
  color: var(--muted);
  padding: 6px 0;
}
.total-text {
  font-size: 11.5px;
  color: var(--muted);
}
.chunk-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
}
.chunk-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 11px 13px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--surface);
}
.chunk-card.is-off {
  background: var(--surface-2);
  opacity: 0.82;
}
.chunk-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.chunk-no {
  font-size: 11px;
  color: var(--muted-2);
}
.chunk-q {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.chunk-content {
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-2);
  white-space: pre-wrap;
}
.chunk-content.is-clamp {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.chunk-more {
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--ink-2);
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
}
.chunk-more p {
  margin: 0;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.import-result {
  margin-top: 10px;
  font-size: 12px;
  color: var(--ink-2);
}
</style>
