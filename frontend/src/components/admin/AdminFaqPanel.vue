<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../AppIcon.vue'
import AppModal from '../AppModal.vue'
import Pager from '../Pager.vue'
import { faqApi } from '../../lib/api'
import { usePagedQuery } from '../../composables/usePagedQuery'
import { toast } from '../../stores/toast'
import { FAQ_CATEGORY, fmtDateTime } from '../../lib/format'

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize } =
  usePagedQuery(faqApi.page, { keyword: '', category: '', status: '' }, { pageSize: 10 })

const CATEGORY_OPTIONS = [
  { value: '', label: '全部分类' },
  { value: 1, label: '训练方案' },
  { value: 2, label: '用眼生活' },
  { value: 3, label: '心理与家庭' },
  { value: 4, label: '事务办理' },
]

const formOpen = ref(false)
const editing = ref(null)
const formError = ref('')
const busy = ref(false)
const expanded = ref(null)

const emptyForm = () => ({ category: 3, question: '', keywords: '', answer: '', priority: 50, status: 1 })
const form = reactive(emptyForm())

let searchTimer = null

function openCreate() {
  editing.value = null
  Object.assign(form, emptyForm())
  formError.value = ''
  formOpen.value = true
}

function openEdit(row) {
  editing.value = row
  Object.assign(form, {
    category: row.category ?? 3,
    question: row.question || '',
    keywords: row.keywords || '',
    answer: row.answer || '',
    priority: row.priority ?? 50,
    status: row.status ?? 1,
  })
  formError.value = ''
  formOpen.value = true
}

async function submitForm() {
  if (!form.question.trim()) {
    formError.value = '请填写标准问题'
    return
  }
  if (!form.answer.trim()) {
    formError.value = '请填写标准答案'
    return
  }
  busy.value = true
  formError.value = ''
  try {
    if (editing.value) {
      await faqApi.update(editing.value.id, { ...form })
      toast.success('条目已更新')
    } else {
      await faqApi.create({ ...form })
      toast.success('条目已新增')
    }
    formOpen.value = false
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    busy.value = false
  }
}

async function toggleStatus(row) {
  const next = Number(row.status) === 1 ? 0 : 1
  try {
    await faqApi.update(row.id, {
      category: row.category,
      question: row.question,
      keywords: row.keywords,
      answer: row.answer,
      priority: row.priority,
      status: next,
    })
    row.status = next
    toast.success(next === 1 ? '已启用' : '已停用')
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function remove(row) {
  if (!window.confirm(`删除「${row.question}」？删除后本地兜底将不再命中该问题。`)) return
  try {
    await faqApi.remove(row.id)
    toast.success('已删除')
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
  }
}

const toggleExpand = (id) => (expanded.value = expanded.value === id ? null : id)

watch(
  () => filters.keyword,
  () => {
    clearTimeout(searchTimer)
    searchTimer = setTimeout(search, 320)
  }
)
watch(
  () => [filters.category, filters.status],
  () => search()
)

onMounted(load)
</script>

<template>
  <div class="panel">
    <div class="faq-head">
      <p class="faq-note">
        <AppIcon name="info" :size="14" />
        这里是大模型不可用时的本地兜底知识库。命中逻辑：关键词 ×10、整句 ×20、话题 ×5、字面相似度 ×4。
      </p>
    </div>

    <div class="toolbar">
      <label class="search-box">
        <AppIcon name="search" :size="15" />
        <input v-model="filters.keyword" class="input" placeholder="问题 / 关键词" />
      </label>
      <select v-model="filters.category" class="control">
        <option v-for="o in CATEGORY_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
      </select>
      <select v-model="filters.status" class="control">
        <option value="">全部状态</option>
        <option :value="1">已启用</option>
        <option :value="0">已停用</option>
      </select>

      <div class="grow" />

      <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
      </button>
      <button class="btn btn-primary" @click="openCreate">
        <AppIcon name="plus" :size="15" />
        新增条目
      </button>
    </div>

    <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

    <div class="faq-list">
      <template v-if="loading">
        <div v-for="n in 5" :key="`sk-${n}`" class="faq-card">
          <div class="skeleton" style="height: 16px; width: 55%" />
          <div class="skeleton" style="height: 14px; margin-top: 9px; width: 82%" />
        </div>
      </template>

      <article v-for="row in list" v-else :key="row.id" class="faq-card" :class="{ 'is-off': Number(row.status) !== 1 }">
        <div class="faq-row">
          <span class="badge badge-outline">{{ row.categoryName || FAQ_CATEGORY[row.category] || '未分类' }}</span>
          <h4 class="faq-q">{{ row.question }}</h4>
          <span class="badge" :class="Number(row.status) === 1 ? 'badge-teal' : 'badge-red'">
            {{ Number(row.status) === 1 ? '启用中' : '已停用' }}
          </span>
        </div>

        <p class="faq-a" :class="{ 'is-clamp': expanded !== row.id }">{{ row.answer }}</p>

        <div class="faq-meta">
          <span v-if="row.keywords" class="meta-item">
            <AppIcon name="search" :size="12" />
            {{ row.keywords }}
          </span>
          <span class="meta-item">优先级 {{ row.priority }}</span>
          <span class="meta-item">命中 {{ row.hitCount ?? 0 }} 次</span>
          <span class="meta-item">{{ fmtDateTime(row.updateTime) }}</span>

          <div class="grow" />

          <button v-if="(row.answer || '').length > 64" class="link-btn" @click="toggleExpand(row.id)">
            {{ expanded === row.id ? '收起' : '展开' }}
          </button>
          <button class="link-btn" @click="openEdit(row)">编辑</button>
          <button class="link-btn" @click="toggleStatus(row)">{{ Number(row.status) === 1 ? '停用' : '启用' }}</button>
          <button class="link-btn danger" @click="remove(row)">删除</button>
        </div>
      </article>
    </div>

    <div v-if="isEmpty" class="empty">
      <div class="empty-mark"><AppIcon name="fileText" :size="20" /></div>
      <div class="empty-title">知识库里还没有条目</div>
      <div class="empty-desc">补充常见问题能显著提升离线状态下的回答质量</div>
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

    <AppModal
      :open="formOpen"
      :title="editing ? '编辑条目' : '新增条目'"
      desc="问题描述患者会怎么问，答案写成口语，别写成说明书"
      width="600px"
      @close="formOpen = false"
    >
      <div class="form-grid">
        <label class="field">
          <span class="label">分类</span>
          <select v-model="form.category" class="select">
            <option :value="1">训练方案</option>
            <option :value="2">用眼生活</option>
            <option :value="3">心理与家庭</option>
            <option :value="4">事务办理</option>
          </select>
        </label>
        <label class="field">
          <span class="label">优先级（越大越优先）</span>
          <input v-model.number="form.priority" class="input" type="number" min="0" max="100" />
        </label>
        <label class="field span-2">
          <span class="label">标准问题 <em>*</em></span>
          <input v-model="form.question" class="input" placeholder="例如：遮盖训练每天要戴多久" />
        </label>
        <label class="field span-2">
          <span class="label">关键词（逗号分隔）</span>
          <input v-model="form.keywords" class="input" placeholder="漏服,忘记吃药,补服" />
        </label>
        <label class="field span-2">
          <span class="label">标准答案 <em>*</em></span>
          <textarea v-model="form.answer" class="textarea" rows="6" placeholder="按要点分句，避免长段落" />
        </label>
        <label class="field span-2">
          <span class="label">状态</span>
          <select v-model="form.status" class="select">
            <option :value="1">启用</option>
            <option :value="0">停用</option>
          </select>
        </label>
      </div>
      <div v-if="formError" class="form-error" style="margin-top: 13px">{{ formError }}</div>
      <template #footer>
        <button class="btn btn-ghost" @click="formOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitForm">
          <span v-if="busy" class="spinner" />
          {{ busy ? '保存中' : '保存' }}
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.faq-head {
  padding: 12px 16px 0;
}
.faq-note {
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
.faq-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
}
.faq-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 13px 15px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--surface);
}
.faq-card.is-off {
  background: var(--surface-2);
}
.faq-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.faq-q {
  flex: 1;
  min-width: 180px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
}
.faq-a {
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-2);
  white-space: pre-wrap;
}
.faq-a.is-clamp {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.faq-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding-top: 8px;
  border-top: 1px dashed var(--line-soft);
  font-size: 11.5px;
  color: var(--muted-2);
}
.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.link-btn {
  font-size: 11.5px;
  color: var(--primary);
  padding: 2px 4px;
  border-radius: 5px;
}
.link-btn:hover {
  background: var(--primary-soft, rgba(15, 118, 110, 0.08));
}
.link-btn.danger {
  color: var(--crisis);
}
.label em {
  color: var(--crisis);
  font-style: normal;
}
</style>
