<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import AppModal from '../components/AppModal.vue'
import RemarkDialog from '../components/RemarkDialog.vue'
import { aiApi, patientApi } from '../lib/api'
import { streamChat } from '../lib/http'
import { canUseWorkbench, session } from '../stores/session'
import { toast } from '../stores/toast'
import {
  conversationStatusName,
  fmtTime,
  originName,
  shortTime,
  sourceName,
  timeAgo,
  topicName,
} from '../lib/format'

const route = useRoute()
const router = useRouter()

const conversations = ref([])
const convLoading = ref(true)
const activeId = ref(null)
const messages = ref([])
const msgLoading = ref(false)
const keyword = ref('')
const draft = ref('')
const streaming = ref(false)
const streamError = ref('')
const riskFlag = ref(false)
const streamMeta = ref(null)
const aiStatus = ref(null)
const patients = ref([])
const attachPatientId = ref('')
const transferring = ref(false)
const transferDialog = ref(false)
const closeDialog = ref(false)
const deleteTarget = ref(null)
const deleteBusy = ref(false)
const mobileListOpen = ref(false)
const scrollBox = ref(null)
const textareaRef = ref(null)
const stickToBottom = ref(true)

let controller = null
let searchTimer = null

const activeConv = computed(() => conversations.value.find((c) => c.id === activeId.value) || null)
const isClosed = computed(() => activeConv.value?.status === 3)
const isTransferred = computed(() => activeConv.value?.status === 2)
const staff = computed(() => canUseWorkbench.value)
const ragReady = computed(() => Boolean(aiStatus.value?.ragEnabled && aiStatus.value?.vectorEnabled))
const modeText = computed(() => {
  if (!aiStatus.value) return ''
  if (aiStatus.value.mode !== 'bailian') return '本地知识库'
  return `${aiStatus.value.model || 'qwen'}${ragReady.value ? ' · RAG 知识库' : ''}`
})
const generationText = computed(() => {
  if (ragReady.value) return 'RAG 知识库检索（依据片段可展开查看）'
  return aiStatus.value?.mode === 'bailian' ? '百炼大模型' : '本地知识库'
})

const suggestions = [
  '遮盖训练每天要戴多久？孩子总偷偷摘',
  '孩子不肯戴眼镜，说同学笑他，怎么办',
  '近视一年涨 50 度，算快吗',
  '怎么预约复查，要带什么材料',
]

const canSend = computed(
  () => draft.value.trim().length > 0 && !streaming.value && !isClosed.value
)

/* ---------------- 数据加载 ---------------- */

async function loadConversations(showLoading = true) {
  if (showLoading) convLoading.value = true
  try {
    const data = await aiApi.conversations({
      pageNum: 1,
      pageSize: 30,
      keyword: keyword.value.trim() || undefined,
    })
    conversations.value = data?.list || []
  } catch (e) {
    toast.error(e.message || '会话列表加载失败')
  } finally {
    convLoading.value = false
  }
}

async function loadMessages(id) {
  if (!id) {
    messages.value = []
    return
  }
  msgLoading.value = true
  streamError.value = ''
  riskFlag.value = false
  try {
    const list = await aiApi.messages(id)
    messages.value = (list || []).map((m) => ({
      id: m.id,
      messageId: m.role === 'assistant' ? m.id : null,
      role: m.role,
      content: m.content,
      source: m.source,
      risk: Boolean(m.risk),
      citations: m.citations || [],
      costMs: m.costMs ?? null,
      feedback: m.feedback ?? null,
      createTime: m.createTime,
    }))
    riskFlag.value = messages.value.some((m) => m.risk)
    await scrollToBottom(true)
  } catch (e) {
    toast.error(e.message || '消息加载失败')
  } finally {
    msgLoading.value = false
  }
}

async function loadInitial() {
  loadConversations()
  aiApi.status().then((data) => (aiStatus.value = data)).catch(() => {})
  if (session.user?.role !== 1) {
    patientApi
      .page({ pageNum: 1, pageSize: 50 })
      .then((data) => (patients.value = data?.list || []))
      .catch(() => {})
  }

  const fromQuery = route.query.conversation
  if (fromQuery) {
    const id = Number(fromQuery)
    if (Number.isFinite(id)) {
      await openConversation(id)
    }
  }
}

/* ---------------- 会话操作 ---------------- */

async function openConversation(id) {
  if (streaming.value) stopStream()
  activeId.value = id
  attachPatientId.value = ''
  mobileListOpen.value = false
  await loadMessages(id)
}

function newConversation() {
  if (streaming.value) stopStream()
  activeId.value = null
  messages.value = []
  riskFlag.value = false
  streamMeta.value = null
  streamError.value = ''
  draft.value = ''
  attachPatientId.value = ''
  if (route.query.conversation) router.replace({ path: '/assistant' })
  nextTick(() => textareaRef.value?.focus())
}

function askRemove(conv) {
  deleteTarget.value = conv
}

async function confirmRemove() {
  const conv = deleteTarget.value
  if (!conv) return
  deleteBusy.value = true
  try {
    await aiApi.remove(conv.id)
    toast.success('会话已删除')
    if (activeId.value === conv.id) newConversation()
    deleteTarget.value = null
    await loadConversations(false)
  } catch (e) {
    toast.error(e.message || '删除失败')
  } finally {
    deleteBusy.value = false
  }
}

async function doTransfer(reason) {
  if (!activeId.value) return
  transferring.value = true
  try {
    await aiApi.transfer(activeId.value, reason || '用户申请人工协助')
    toast.success('已转人工，随访顾问会尽快联系')
    transferDialog.value = false
    await loadConversations(false)
  } catch (e) {
    toast.error(e.message || '转人工失败')
  } finally {
    transferring.value = false
  }
}

async function markHandled() {
  try {
    await aiApi.handleTransfer(activeId.value)
    toast.success('已标记跟进完成')
    await loadConversations(false)
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function doClose() {
  try {
    await aiApi.close(activeId.value)
    toast.success('会话已结束')
    closeDialog.value = false
    await loadConversations(false)
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

/* ---------------- 发送与流式接收 ---------------- */

function scrollToBottom(force = false) {
  return nextTick(() => {
    const el = scrollBox.value
    if (!el) return
    if (force || stickToBottom.value) {
      el.scrollTop = el.scrollHeight
    }
  })
}

function onScroll() {
  const el = scrollBox.value
  if (!el) return
  stickToBottom.value = el.scrollHeight - el.scrollTop - el.clientHeight < 80
}

async function send(textOverride) {
  const content = (textOverride ?? draft.value).trim()
  if (!content || streaming.value) return
  if (isClosed.value) {
    toast.warning('会话已结束，请新建对话')
    return
  }
  if (content.length > 1000) {
    toast.warning('单条消息最多 1000 字')
    return
  }

  draft.value = ''
  streamError.value = ''
  streaming.value = true
  stickToBottom.value = true

  messages.value.push({
    id: `local-${Date.now()}`,
    role: 'user',
    content,
    risk: false,
    createTime: new Date().toISOString(),
  })

  const reply = reactive({
    id: `stream-${Date.now()}`,
    messageId: null,
    role: 'assistant',
    content: '',
    source: '',
    references: [],
    citations: [],
    risk: false,
    costMs: null,
    feedback: null,
    feedbackBusy: false,
    streaming: true,
    error: '',
    createTime: new Date().toISOString(),
  })
  messages.value.push(reply)
  scrollToBottom(true)

  controller = new AbortController()
  let streamed = false

  try {
    await streamChat(
      {
        conversationId: activeId.value || undefined,
        content,
        patientId: attachPatientId.value ? Number(attachPatientId.value) : undefined,
      },
      {
        onMeta(meta) {
          const isNew = !activeId.value
          if (isNew && meta?.conversationId) {
            activeId.value = meta.conversationId
            router.replace({ path: '/assistant', query: { conversation: String(meta.conversationId) } })
          }
          streamMeta.value = meta
          riskFlag.value = Boolean(meta?.risk)
          if (meta?.risk) reply.risk = true
          if (isNew) {
            loadConversations(false)
          }
        },
        onDelta(piece) {
          streamed = true
          reply.content += piece
          scrollToBottom()
        },
        onDone(result) {
          reply.streaming = false
          reply.source = result?.source || ''
          reply.references = result?.references || []
          reply.citations = result?.citations || []
          reply.messageId = result?.replyMessageId ?? null
          reply.costMs = result?.costMs ?? null
          if (result?.suggestTransfer) riskFlag.value = true
          loadConversations(false)
          scrollToBottom()
        },
        onError(message) {
          reply.streaming = false
          reply.error = message || '生成回复失败'
          streamError.value = reply.error
          if (!reply.content) reply.content = ''
          loadConversations(false)
        },
      },
      { signal: controller.signal }
    )
  } catch (e) {
    reply.streaming = false
    if (e.name === 'AbortError') {
      reply.content = reply.content || '（已停止生成）'
    } else {
      reply.error = e.message || '网络异常'
      streamError.value = reply.error
      toast.error(e.message || '发送失败')
    }
  } finally {
    streaming.value = false
    reply.streaming = false
    controller = null
    if (!streamed && !reply.content && !reply.error) reply.content = '（未收到回复内容）'
    scrollToBottom()
  }
}

async function submitFeedback(msg, rating) {
  if (!msg.messageId || msg.feedbackBusy) return
  if (msg.feedback === rating) return
  msg.feedbackBusy = true
  try {
    await aiApi.feedback(msg.messageId, { rating, tags: '', remark: '' })
    msg.feedback = rating
    toast.success(rating === 1 ? '已标记有帮助' : '已记录，感谢反馈')
  } catch (e) {
    toast.error(e.message || '反馈失败')
  } finally {
    msg.feedbackBusy = false
  }
}

function stopStream() {
  controller?.abort()
  controller = null
}

function onKeydown(event) {
  if (event.key !== 'Enter' || event.shiftKey) return
  if (event.isComposing) return
  event.preventDefault()
  send()
}

function autoGrow() {
  const el = textareaRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 132)}px`
}

watch(draft, () => nextTick(autoGrow))

watch(keyword, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => loadConversations(false), 320)
})

onMounted(() => {
  loadInitial()
  nextTick(() => textareaRef.value?.focus())
})

onBeforeUnmount(() => {
  stopStream()
  clearTimeout(searchTimer)
})
</script>

<template>
  <div class="assistant" :class="{ 'show-list': mobileListOpen }">
    <!-- 会话列表 -->
    <aside class="conv-panel">
      <header class="conv-head">
        <div class="conv-title-row">
          <span class="conv-heading">对话</span>
          <div class="conv-head-actions">
            <button class="icon-btn conv-close" title="收起列表" @click="mobileListOpen = false">
              <AppIcon name="close" :size="15" />
            </button>
            <button class="btn btn-primary btn-sm" @click="newConversation">
              <AppIcon name="plus" :size="14" />
              新建
            </button>
          </div>
        </div>
        <div class="search">
          <AppIcon name="search" :size="14" class="search-icon" />
          <input v-model="keyword" class="search-input" placeholder="搜索会话" />
          <button v-if="keyword" class="search-clear" @click="keyword = ''">
            <AppIcon name="close" :size="12" />
          </button>
        </div>
      </header>

      <div class="conv-list">
        <div v-if="convLoading" class="conv-skeletons">
          <div v-for="n in 5" :key="n" class="conv-sk">
            <div class="skeleton" style="width: 60%; height: 12px" />
            <div class="skeleton" style="width: 88%; height: 10px" />
          </div>
        </div>

        <div v-else-if="!conversations.length" class="empty conv-empty">
          <span class="empty-mark"><AppIcon name="chat" :size="20" /></span>
          <span class="empty-title">{{ keyword ? '没有匹配的会话' : '还没有对话' }}</span>
          <span class="empty-desc">{{ keyword ? '换个关键词试试' : '点击右上角「新建」开始第一次咨询' }}</span>
        </div>

        <template v-else>
          <div
            v-for="conv in conversations"
            :key="conv.id"
            class="conv"
            :class="{ 'is-active': conv.id === activeId }"
            role="button"
            tabindex="0"
            @click="openConversation(conv.id)"
            @keydown.enter="openConversation(conv.id)"
          >
            <div class="conv-row">
              <span class="conv-name">{{ conv.title }}</span>
              <span class="conv-time">{{ shortTime(conv.lastTime || conv.createTime) }}</span>
            </div>
            <p class="conv-preview">{{ conv.lastMessage || '暂无消息' }}</p>
            <div class="conv-tags">
              <span class="badge">{{ topicName(conv.topic) }}</span>
              <span v-if="conv.status === 2" class="badge badge-red">待跟进</span>
              <span v-else-if="conv.status === 3" class="badge badge-outline">已结束</span>
              <span v-if="conv.patientName" class="badge badge-outline">{{ conv.patientName }}</span>
            </div>
            <button class="conv-del" title="删除会话" @click.stop="askRemove(conv)">
              <AppIcon name="trash" :size="13" />
            </button>
          </div>
        </template>
      </div>

      <footer class="conv-foot">
        <span class="mode-dot" :class="{ 'is-local': aiStatus?.mode !== 'bailian' }" />
        {{ modeText || '正在获取 AI 状态' }}
      </footer>
    </aside>

    <!-- 聊天区 -->
    <section class="chat">
      <header class="chat-head">
        <div class="chat-title">
          <div class="chat-title-main">
            <button class="icon-btn list-toggle" title="会话列表" @click="mobileListOpen = !mobileListOpen">
              <AppIcon name="chat" :size="16" />
            </button>
            <h3>{{ activeConv?.title || '新对话' }}</h3>
            <span v-if="activeConv" class="badge" :class="activeConv.status === 2 ? 'badge-red' : activeConv.status === 3 ? 'badge-outline' : 'badge-teal'">
              {{ conversationStatusName(activeConv.status) }}
            </span>
            <span v-if="activeConv" class="badge badge-outline">{{ topicName(activeConv.topic) }}</span>
            <span v-if="activeConv?.patientName" class="badge badge-blue">
              患者 · {{ activeConv.patientName }}
            </span>
          </div>
          <p class="chat-sub">
            <template v-if="activeConv">最近更新 {{ timeAgo(activeConv.lastTime || activeConv.createTime) }}</template>
            <template v-else>对话内容会留痕，用于随访顾问跟进</template>
          </p>
        </div>

        <div class="chat-actions">
          <select
            v-if="!activeId && staff && patients.length"
            v-model="attachPatientId"
            class="select patient-select"
            title="把这次咨询关联到患者档案，方便顾问跟进"
          >
            <option value="">不关联患者</option>
            <option v-for="p in patients" :key="p.id" :value="p.id">
              {{ p.realName }}{{ p.primaryDisease ? ` · ${p.primaryDisease}` : '' }}
            </option>
          </select>

          <button
            v-if="activeId && isTransferred"
            class="btn btn-primary btn-sm"
            @click="markHandled"
          >
            <AppIcon name="check" :size="14" />
            标记已跟进
          </button>
          <button
            v-else-if="activeId && !isClosed"
            class="btn btn-ghost btn-sm"
            @click="transferDialog = true"
          >
            <AppIcon name="phone" :size="14" />
            转人工
          </button>
          <button
            v-if="activeId && !isClosed"
            class="btn btn-quiet btn-sm"
            @click="closeDialog = true"
          >
            结束会话
          </button>
        </div>
      </header>

      <div ref="scrollBox" class="messages" @scroll.passive="onScroll">
        <!-- 欢迎 -->
        <div v-if="!messages.length && !msgLoading" class="welcome">
          <span class="welcome-mark">
            <AppIcon name="leaf" :size="24" :stroke-width="1.7" />
          </span>
          <h2>你好，我是心屿 AI 助手</h2>
          <p>
            训练方案、用眼习惯、孩子配合和复查流程都可以问我。如果出现突然视力下降、眼外伤这类情况，我会直接提示你就近就医。
          </p>
          <div class="suggestions">
            <button
              v-for="item in suggestions"
              :key="item"
              class="suggestion"
              @click="send(item)"
            >
              {{ item }}
              <AppIcon name="arrowRight" :size="13" />
            </button>
          </div>
          <p class="welcome-foot">
            <AppIcon name="info" :size="12" />
            AI 回复不能替代医生诊断；出现突然视力下降、眼外伤等急症请立即前往眼科急诊或拨打 120
          </p>
        </div>

        <div v-if="msgLoading" class="msg-skeletons">
          <div v-for="n in 3" :key="n" class="skeleton" style="height: 54px; width: 62%" />
        </div>

        <!-- 风险提示条 -->
        <div v-if="riskFlag && !msgLoading" class="risk-banner">
          <span class="risk-icon"><AppIcon name="shieldAlert" :size="16" /></span>
          <div class="risk-text">
            <strong>检测到高风险表达</strong>
            <p>会话已自动转交随访顾问。如果出现眼睛剧痛、突然看不清、眼外伤等情况，请立即前往最近的眼科急诊或拨打 120。</p>
          </div>
        </div>

        <!-- 消息 -->
        <template v-if="!msgLoading">
          <div
            v-for="(msg, index) in messages"
            :key="msg.id || index"
            class="row"
            :class="msg.role === 'user' ? 'row-user' : 'row-ai'"
          >
            <span v-if="msg.role === 'assistant'" class="ai-avatar">
              <AppIcon name="leaf" :size="15" :stroke-width="1.9" />
            </span>

            <div class="bubble-wrap">
              <div
                class="bubble"
                :class="[msg.role === 'user' ? 'bubble-user' : 'bubble-ai', { 'bubble-risk': msg.risk }]"
              >
                <template v-if="msg.content">{{ msg.content }}</template>
                <span v-if="msg.streaming && msg.content" class="caret" />
                <span v-if="msg.streaming && !msg.content" class="thinking">
                  <i /><i /><i />
                </span>
                <p v-if="msg.error" class="bubble-error">
                  <AppIcon name="alert" :size="13" />
                  {{ msg.error }}
                </p>
              </div>

              <div v-if="msg.role === 'assistant' && !msg.streaming" class="bubble-meta">
                <span v-if="msg.risk" class="badge badge-red">风险</span>
                <span v-if="msg.source" class="meta-text">{{ sourceName(msg.source) }}</span>
                <span v-if="msg.costMs" class="meta-text">{{ msg.costMs }} ms</span>
                <span v-if="msg.createTime" class="meta-text time">{{ fmtTime(msg.createTime) }}</span>
                <span v-if="msg.messageId" class="feedback">
                  <button
                    class="fb-btn"
                    :class="{ 'is-on': msg.feedback === 1 }"
                    :disabled="msg.feedbackBusy"
                    @click="submitFeedback(msg, 1)"
                  >有帮助</button>
                  <button
                    class="fb-btn"
                    :class="{ 'is-on': msg.feedback === -1 }"
                    :disabled="msg.feedbackBusy"
                    @click="submitFeedback(msg, -1)"
                  >没帮助</button>
                </span>
              </div>

              <details
                v-if="msg.role === 'assistant' && !msg.streaming && msg.citations && msg.citations.length"
                class="cites"
              >
                <summary class="cites-summary">依据来源 {{ msg.citations.length }} 条</summary>
                <ul class="cite-list">
                  <li
                    v-for="c in msg.citations"
                    :key="`${c.citeIndex}-${c.chunkId}`"
                    class="cite-item"
                    :class="{ 'is-cited': c.cited }"
                  >
                    <div class="cite-head">
                      <span class="cite-idx">[{{ c.citeIndex }}]</span>
                      <span class="cite-title">{{ c.title }}</span>
                      <span v-if="c.score != null" class="cite-score">{{ Math.round(c.score * 100) }}%</span>
                      <span v-if="c.origin" class="badge badge-outline">{{ originName(c.origin) }}</span>
                      <span v-if="c.cited" class="badge badge-teal">已引用</span>
                    </div>
                    <p v-if="c.sourceTitle" class="cite-source">{{ c.sourceTitle }}</p>
                    <p v-if="c.snippet" class="cite-snippet">{{ c.snippet }}</p>
                  </li>
                </ul>
              </details>
              <div
                v-else-if="msg.role === 'assistant' && !msg.streaming && msg.references && msg.references.length"
                class="ref-list"
              >
                <span v-for="ref in msg.references" :key="ref" class="ref">{{ ref }}</span>
              </div>
            </div>
          </div>
        </template>

        <div v-if="!messages.length && !msgLoading" class="scroll-anchor" />
      </div>

      <footer class="composer">
        <div class="composer-box" :class="{ 'is-disabled': isClosed }">
          <textarea
            ref="textareaRef"
            v-model="draft"
            class="composer-input"
            rows="1"
            :placeholder="isClosed ? '会话已结束，点击「新建」开始新的对话' : '说说你现在的情况…'"
            :disabled="isClosed"
            maxlength="1000"
            @keydown="onKeydown"
          />
          <div class="composer-bar">
            <span class="composer-hint">
              <template v-if="isClosed">已结束的会话不能再发送消息</template>
              <template v-else>Enter 发送 · Shift + Enter 换行</template>
            </span>
            <span v-if="draft.length > 800" class="composer-count">{{ draft.length }}/1000</span>
            <button v-if="streaming" class="btn btn-ghost btn-sm stop-btn" @click="stopStream">
              <AppIcon name="stop" :size="13" />
              停止
            </button>
            <button v-else class="send-btn" :disabled="!canSend" @click="send()">
              <AppIcon name="send" :size="15" />
            </button>
          </div>
        </div>
        <p class="disclaimer">
          回复由{{ generationText }}生成，仅作健康教育与训练指导，不构成诊断或验光意见。
        </p>
      </footer>
    </section>

    <RemarkDialog
      :open="transferDialog"
      title="转人工"
      desc="转人工后会话会出现在随访顾问的工作台待办中"
      label="转人工原因"
      placeholder="例如：用户希望电话沟通用药问题"
      confirm-text="确认转人工"
      :loading="transferring"
      @close="transferDialog = false"
      @confirm="doTransfer"
    />

    <AppModal
      :open="closeDialog"
      title="结束这次会话？"
      desc="结束后不能继续发送消息，用户需要新建对话"
      width="400px"
      @close="closeDialog = false"
    >
      <p class="close-note">已产生的聊天记录会保留，随访顾问仍可在会话列表中查看。</p>
      <template #footer>
        <button class="btn btn-ghost" @click="closeDialog = false">再想想</button>
        <button class="btn btn-danger" @click="doClose">确认结束</button>
      </template>
    </AppModal>

    <AppModal
      :open="Boolean(deleteTarget)"
      title="删除这个会话？"
      :desc="deleteTarget ? `「${deleteTarget.title}」及其聊天记录将被删除` : ''"
      width="400px"
      @close="deleteTarget = null"
    >
      <p class="close-note">删除后不可恢复。如果只是想不再显示在待办里，可以在工作台把转人工标记为已跟进。</p>
      <template #footer>
        <button class="btn btn-ghost" @click="deleteTarget = null">取消</button>
        <button class="btn btn-danger" :disabled="deleteBusy" @click="confirmRemove">
          <AppIcon v-if="deleteBusy" name="refresh" :size="14" class="spin" />
          确认删除
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.assistant {
  display: grid;
  grid-template-columns: 286px minmax(0, 1fr);
  height: calc(100vh - 144px);
  min-height: 560px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  overflow: hidden;
  max-width: 1240px;
  margin: 0 auto;
}

/* ---------------- 会话列表 ---------------- */
.conv-panel {
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--line-soft);
  background: var(--surface-2);
  min-height: 0;
}

.conv-head {
  padding: 13px 12px 10px;
  border-bottom: 1px solid var(--line-soft);
}
.conv-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 9px;
}
.conv-heading {
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--ink-2);
}
.conv-head-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
.conv-close {
  display: none;
}
.list-toggle {
  display: none;
}

.search {
  position: relative;
}
.search-icon {
  position: absolute;
  left: 9px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--muted-2);
}
.search-input {
  width: 100%;
  height: 32px;
  padding: 0 26px 0 28px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface);
  font-size: 12.5px;
  outline: none;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.search-input:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.1);
}
.search-clear {
  position: absolute;
  right: 7px;
  top: 50%;
  transform: translateY(-50%);
  display: flex;
  padding: 2px;
  color: var(--muted-2);
  border-radius: 4px;
}
.search-clear:hover {
  color: var(--ink);
  background: var(--surface-3);
}

.conv-list {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
}

.conv-skeletons {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.conv-sk {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 11px 10px;
}

.conv-empty {
  padding: 40px 12px;
}

.conv {
  position: relative;
  padding: 9px 10px;
  border-radius: 10px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: background 0.15s ease, border-color 0.15s ease;
}
.conv + .conv {
  margin-top: 2px;
}
.conv:hover {
  background: var(--surface);
  border-color: var(--line-soft);
}
.conv.is-active {
  background: var(--surface);
  border-color: var(--primary-soft-2);
  box-shadow: var(--shadow-xs);
}
.conv.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 11px;
  bottom: 11px;
  width: 2.5px;
  border-radius: 99px;
  background: var(--primary);
}
.conv-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.conv-name {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.conv-time {
  font-size: 10px;
  color: var(--muted-2);
  flex: none;
}
.conv-preview {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  padding-right: 14px;
}
.conv-tags {
  display: flex;
  gap: 4px;
  margin-top: 5px;
  flex-wrap: wrap;
}
.conv-tags .badge {
  height: 18px;
  font-size: 10px;
  padding: 0 6px;
}
.conv-del {
  position: absolute;
  right: 6px;
  bottom: 6px;
  display: none;
  padding: 3px;
  border-radius: 5px;
  color: var(--muted-2);
  background: var(--surface);
}
.conv:hover .conv-del {
  display: flex;
}
.conv-del:hover {
  color: var(--crisis);
  background: var(--crisis-soft);
}

.conv-foot {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 9px 13px;
  border-top: 1px solid var(--line-soft);
  font-size: 10.5px;
  color: var(--muted-2);
  background: var(--surface);
}
.mode-dot {
  width: 5px;
  height: 5px;
  border-radius: 99px;
  background: var(--primary);
}
.mode-dot.is-local {
  background: var(--warn);
}

/* ---------------- 聊天区 ---------------- */
.chat {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}

.chat-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 13px 18px;
  border-bottom: 1px solid var(--line-soft);
}
.chat-title {
  min-width: 0;
}
.chat-title-main {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}
.chat-title-main h3 {
  font-family: var(--font-display);
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.01em;
  max-width: 420px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.chat-sub {
  margin-top: 2px;
  font-size: 11px;
  color: var(--muted-2);
}
.chat-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
}
.patient-select {
  height: 30px;
  padding: 0 26px 0 9px;
  font-size: 12px;
  width: auto;
  max-width: 190px;
  background-position: right 7px center;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 18px 18px 8px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  scroll-behavior: smooth;
}

/* 欢迎态 */
.welcome {
  margin: auto;
  max-width: 470px;
  text-align: center;
  padding: 20px 12px;
}
.welcome-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  border-radius: 14px;
  background: var(--primary-soft);
  color: var(--primary);
  margin-bottom: 14px;
}
.welcome h2 {
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 0.02em;
}
.welcome > p {
  margin-top: 8px;
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--muted);
}
.suggestions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px;
  margin-top: 18px;
}
.suggestion {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  font-size: 11.5px;
  color: var(--ink-2);
  text-align: left;
  transition: all 0.15s ease;
}
.suggestion:hover {
  border-color: var(--primary-soft-2);
  background: var(--primary-soft);
  color: var(--primary-ink);
}
.suggestion svg {
  flex: none;
  opacity: 0.5;
}
.welcome-foot {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 16px !important;
  font-size: 10.5px !important;
  color: var(--muted-2) !important;
}

.msg-skeletons {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.risk-banner {
  position: sticky;
  top: -1px;
  z-index: 3;
  display: flex;
  gap: 10px;
  padding: 11px 13px;
  border-radius: 11px;
  background: var(--crisis-soft);
  border: 1px solid var(--crisis-line);
  box-shadow: 0 8px 18px -16px rgba(191, 63, 56, 0.7);
}
.risk-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: #f6d9d5;
  color: var(--crisis);
  flex: none;
}
.risk-text strong {
  display: block;
  font-size: 12.5px;
  color: var(--crisis);
  margin-bottom: 2px;
}
.risk-text p {
  font-size: 11.5px;
  line-height: 1.65;
  color: #8d3b36;
}

/* 消息气泡 */
.row {
  display: flex;
  gap: 9px;
  align-items: flex-start;
}
.row-user {
  justify-content: flex-end;
}
.ai-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 27px;
  height: 27px;
  border-radius: 9px;
  background: var(--primary-soft);
  color: var(--primary);
  flex: none;
  margin-top: 2px;
}
.bubble-wrap {
  max-width: min(76%, 620px);
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.row-user .bubble-wrap {
  align-items: flex-end;
}

.bubble {
  padding: 10px 13px;
  border-radius: 13px;
  font-size: 13.5px;
  line-height: 1.78;
  white-space: pre-wrap;
  word-break: break-word;
  letter-spacing: 0.005em;
}
.bubble-ai {
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  color: var(--ink);
  border-top-left-radius: 4px;
}
.bubble-user {
  background: var(--primary);
  color: #fff;
  border-top-right-radius: 4px;
  box-shadow: 0 6px 16px -14px rgba(15, 118, 110, 0.9);
}
.bubble-risk {
  background: var(--crisis-soft);
  border-color: var(--crisis-line);
  color: #7f332e;
}
.bubble-error {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--crisis);
}

.caret {
  display: inline-block;
  width: 2px;
  height: 14px;
  margin-left: 2px;
  vertical-align: -2px;
  background: currentColor;
  animation: blink 1s steps(2, start) infinite;
}
@keyframes blink {
  50% {
    opacity: 0;
  }
}

.thinking {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  height: 14px;
}
.thinking i {
  width: 5px;
  height: 5px;
  border-radius: 99px;
  background: var(--muted-2);
  animation: bounce 1.1s ease-in-out infinite;
}
.thinking i:nth-child(2) {
  animation-delay: 0.15s;
}
.thinking i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes bounce {
  0%,
  60%,
  100% {
    transform: translateY(0);
    opacity: 0.45;
  }
  30% {
    transform: translateY(-4px);
    opacity: 1;
  }
}

.bubble-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  padding-left: 2px;
}
.meta-text {
  font-size: 10.5px;
  color: var(--muted-2);
}
.meta-text.time {
  margin-left: 2px;
}
.ref {
  font-size: 10.5px;
  color: var(--primary-ink);
  background: var(--primary-soft);
  border-radius: 5px;
  padding: 1px 6px;
}

.ref-list {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.feedback {
  display: inline-flex;
  gap: 4px;
  margin-left: 4px;
}
.fb-btn {
  border: 1px solid var(--line);
  background: var(--surface);
  color: var(--muted);
  font-size: 10.5px;
  line-height: 1;
  padding: 3px 7px;
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.15s ease;
}
.fb-btn:hover:not(:disabled) {
  color: var(--primary-ink);
  border-color: var(--primary);
}
.fb-btn.is-on {
  color: var(--primary-ink);
  background: var(--primary-soft);
  border-color: var(--primary);
}
.fb-btn:disabled {
  opacity: 0.55;
  cursor: default;
}
.cites {
  margin-top: 6px;
  border: 1px solid var(--line-soft);
  border-radius: 9px;
  background: var(--surface-2);
  padding: 6px 9px;
  max-width: 100%;
}
.cites-summary {
  cursor: pointer;
  font-size: 11px;
  color: var(--muted);
  user-select: none;
}
.cite-list {
  list-style: none;
  margin: 7px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.cite-item {
  padding: 7px 8px;
  border-radius: 7px;
  background: var(--surface);
  border: 1px solid var(--line-soft);
}
.cite-item.is-cited {
  border-color: var(--primary);
}
.cite-head {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  font-size: 11.5px;
}
.cite-idx {
  color: var(--primary-ink);
  font-weight: 600;
}
.cite-title {
  color: var(--ink);
  font-weight: 600;
}
.cite-score {
  color: var(--muted-2);
  font-size: 10.5px;
}
.cite-source {
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--muted);
}
.cite-snippet {
  margin-top: 4px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--ink-2);
}

.scroll-anchor {
  height: 1px;
}

/* 输入区 */
.composer {
  padding: 10px 18px 12px;
  border-top: 1px solid var(--line-soft);
  background: var(--surface);
}
.composer-box {
  border: 1px solid var(--line);
  border-radius: 13px;
  background: var(--surface);
  padding: 8px 10px 7px;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.composer-box:focus-within {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.1);
}
.composer-box.is-disabled {
  background: var(--surface-2);
}
.composer-input {
  width: 100%;
  border: 0;
  outline: none;
  resize: none;
  font-size: 13.5px;
  line-height: 1.7;
  max-height: 132px;
  background: transparent;
  padding: 2px 2px 4px;
}
.composer-input::placeholder {
  color: var(--muted-2);
}
.composer-bar {
  display: flex;
  align-items: center;
  gap: 10px;
}
.composer-hint {
  font-size: 10.5px;
  color: var(--muted-2);
}
.composer-count {
  font-size: 10.5px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}
.stop-btn {
  margin-left: auto;
}
.send-btn {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  background: var(--primary);
  color: #fff;
  transition: background 0.15s ease, opacity 0.15s ease;
}
.send-btn:hover:not(:disabled) {
  background: var(--primary-hover);
}
.send-btn:disabled {
  background: var(--surface-3);
  color: var(--muted-2);
  cursor: not-allowed;
}
.disclaimer {
  margin-top: 7px;
  font-size: 10px;
  color: var(--muted-2);
  text-align: center;
  line-height: 1.5;
}

.close-note {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.7;
}

/* ---------------- 响应式 ---------------- */
@media (max-width: 900px) {
  .assistant {
    position: relative;
    grid-template-columns: 1fr;
    height: calc(100vh - 110px);
    min-height: 480px;
  }
  /* 窄屏默认藏列表，用标题栏左侧按钮唤出，铺满整张卡片 */
  .conv-panel {
    display: none;
    position: absolute;
    inset: 0;
    z-index: 6;
    border-right: 0;
    border-radius: inherit;
  }
  .assistant.show-list .conv-panel {
    display: flex;
  }
  .list-toggle,
  .conv-close {
    display: inline-flex;
  }
  .bubble-wrap {
    max-width: 84%;
  }
  .messages {
    padding: 14px 12px 8px;
  }
  .chat-head {
    padding: 11px 12px;
  }
  .composer {
    padding: 8px 12px 10px;
  }
  .suggestions {
    grid-template-columns: 1fr;
  }
}
</style>
