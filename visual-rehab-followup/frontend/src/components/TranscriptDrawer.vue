<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from './AppIcon.vue'
import { aiApi } from '../lib/api'
import { toast } from '../stores/toast'
import { conversationStatusName, fmtTime, sourceName, timeAgo, topicName } from '../lib/format'

const props = defineProps({
  open: { type: Boolean, default: false },
  conversationId: { type: [Number, String], default: null },
})
const emit = defineEmits(['close', 'handled'])

const router = useRouter()
const loading = ref(false)
const detail = ref(null)
const messages = ref([])
const error = ref('')
const busy = ref(false)

const riskMessages = computed(() => messages.value.filter((m) => m.risk))
const isTransferred = computed(() => detail.value?.status === 2)

async function load(id) {
  loading.value = true
  error.value = ''
  detail.value = null
  messages.value = []
  try {
    const [conv, list] = await Promise.all([aiApi.conversation(id), aiApi.messages(id)])
    detail.value = conv
    messages.value = list || []
  } catch (e) {
    error.value = e.message || '加载会话失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.open, props.conversationId],
  ([open, id]) => {
    if (open && id) load(id)
  }
)

async function markHandled() {
  if (!props.conversationId) return
  busy.value = true
  try {
    await aiApi.handleTransfer(props.conversationId)
    toast.success('已标记跟进完成，该会话已从待办中移除')
    emit('handled')
    emit('close')
  } catch (e) {
    toast.error(e.message || '操作失败')
  } finally {
    busy.value = false
  }
}

function openChat() {
  emit('close')
  router.push({ path: '/assistant', query: { conversation: String(props.conversationId) } })
}
</script>

<template>
  <Teleport to="body">
    <Transition name="drawer">
      <div v-if="open" class="drawer-root">
        <div class="drawer-mask" @click="emit('close')" />
        <aside class="drawer">
          <header class="drawer-head">
            <div class="head-main">
              <div class="head-title">
                {{ detail?.patientName || 'AI 会话' }}
                <span
                  v-if="detail"
                  class="badge"
                  :class="isTransferred ? 'badge-red' : 'badge-teal'"
                >
                  {{ conversationStatusName(detail.status) }}
                </span>
              </div>
              <p v-if="detail">{{ detail.title }}</p>
            </div>
            <button class="icon-btn" @click="emit('close')" aria-label="关闭">
              <AppIcon name="close" :size="16" />
            </button>
          </header>

          <div v-if="detail" class="meta-strip">
            <span class="meta-item">
              <AppIcon name="sparkles" :size="13" />
              {{ topicName(detail.topic) }}
            </span>
            <span class="meta-item">
              <AppIcon name="chat" :size="13" />
              {{ detail.messageCount || messages.length }} 条消息
            </span>
            <span class="meta-item">
              <AppIcon name="clock" :size="13" />
              {{ timeAgo(detail.lastTime || detail.createTime) }}
            </span>
          </div>

          <div v-if="detail?.status === 2" class="transfer-note">
            <AppIcon name="shieldAlert" :size="15" />
            <div>
              <strong>转人工原因</strong>
              <p>{{ detail.transferReason || '用户在对话中主动申请人工协助' }}</p>
            </div>
          </div>

          <div class="drawer-body">
            <div v-if="loading" class="loading">
              <div v-for="n in 5" :key="n" class="skeleton sk-row" :style="{ width: `${55 + n * 6}%` }" />
            </div>

            <div v-else-if="error" class="empty">
              <span class="empty-mark"><AppIcon name="alert" :size="20" /></span>
              <span class="empty-title">加载失败</span>
              <span class="empty-desc">{{ error }}</span>
              <button class="btn btn-ghost btn-sm" @click="load(conversationId)">重试</button>
            </div>

            <template v-else>
              <div v-if="riskMessages.length" class="risk-tip">
                <AppIcon name="alert" :size="14" />
                本次对话检测到 {{ riskMessages.length }} 条高风险表达，请优先电话核实安全状况
              </div>

              <div
                v-for="msg in messages"
                :key="msg.id"
                class="msg"
                :class="[msg.role === 'user' ? 'is-user' : 'is-ai', { 'is-risk': msg.risk }]"
              >
                <div class="msg-role">
                  {{ msg.role === 'user' ? '来访者' : 'AI 助手' }}
                  <span v-if="msg.risk" class="badge badge-red">风险</span>
                  <span class="msg-time">{{ fmtTime(msg.createTime) }}</span>
                </div>
                <div class="msg-bubble">{{ msg.content }}</div>
                <div v-if="msg.role === 'assistant' && msg.source" class="msg-source">
                  来源：{{ sourceName(msg.source) }}
                </div>
              </div>

              <div v-if="!messages.length" class="empty">
                <span class="empty-mark"><AppIcon name="chat" :size="20" /></span>
                <span class="empty-title">暂无消息</span>
              </div>
            </template>
          </div>

          <footer class="drawer-foot">
            <button class="btn btn-ghost" @click="openChat">
              <AppIcon name="external" :size="15" />
              打开对话
            </button>
            <button v-if="isTransferred" class="btn btn-primary" :disabled="busy" @click="markHandled">
              <AppIcon v-if="busy" name="refresh" :size="15" class="spin" />
              <AppIcon v-else name="check" :size="15" />
              标记已跟进
            </button>
          </footer>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.drawer-root {
  position: fixed;
  inset: 0;
  z-index: 1900;
}
.drawer-mask {
  position: absolute;
  inset: 0;
  background: rgba(18, 28, 24, 0.34);
  backdrop-filter: blur(2px);
}
.drawer {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: min(460px, 100vw);
  display: flex;
  flex-direction: column;
  background: var(--surface);
  box-shadow: var(--shadow-lg);
}

.drawer-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 18px 18px 12px;
  border-bottom: 1px solid var(--line-soft);
}
.head-main {
  flex: 1;
  min-width: 0;
}
.head-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 600;
}
.head-main p {
  font-size: 12px;
  color: var(--muted);
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meta-strip {
  display: flex;
  gap: 14px;
  padding: 9px 18px;
  border-bottom: 1px solid var(--line-soft);
  background: var(--surface-2);
}
.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--muted);
}

.transfer-note {
  display: flex;
  gap: 8px;
  margin: 14px 18px 0;
  padding: 10px 11px;
  border-radius: 10px;
  background: var(--crisis-soft);
  border: 1px solid var(--crisis-line);
  color: var(--crisis);
  font-size: 12px;
}
.transfer-note strong {
  display: block;
  font-size: 12px;
  margin-bottom: 2px;
}
.transfer-note p {
  color: #8d3b36;
  line-height: 1.55;
}

.drawer-body {
  flex: 1;
  overflow-y: auto;
  padding: 16px 18px 22px;
  display: flex;
  flex-direction: column;
  gap: 13px;
}

.loading {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.sk-row {
  height: 42px;
  border-radius: 10px;
}

.risk-tip {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--crisis-soft);
  color: var(--crisis);
  font-size: 11.5px;
}

.msg {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.msg-role {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: var(--muted-2);
}
.msg-time {
  margin-left: auto;
}
.msg-bubble {
  padding: 9px 12px;
  border-radius: 11px;
  font-size: 13px;
  line-height: 1.72;
  white-space: pre-wrap;
  word-break: break-word;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  color: var(--ink-2);
}
.is-user {
  align-items: flex-end;
}
.is-user .msg-bubble {
  background: var(--primary-soft);
  border-color: transparent;
  color: var(--primary-ink);
  max-width: 88%;
}
.is-ai .msg-bubble {
  max-width: 94%;
}
.is-risk .msg-bubble {
  background: var(--crisis-soft);
  border-color: var(--crisis-line);
  color: #8d3b36;
}
.msg-source {
  font-size: 10.5px;
  color: var(--muted-2);
}

.drawer-foot {
  display: flex;
  justify-content: flex-end;
  gap: 9px;
  padding: 12px 18px;
  border-top: 1px solid var(--line-soft);
  background: var(--surface-2);
}

.drawer-enter-from,
.drawer-leave-to {
  opacity: 0;
}
.drawer-enter-from .drawer,
.drawer-leave-to .drawer {
  transform: translateX(24px);
}
.drawer-enter-active,
.drawer-leave-active {
  transition: opacity 0.2s ease;
}
.drawer-enter-active .drawer,
.drawer-leave-active .drawer {
  transition: transform 0.26s cubic-bezier(0.22, 1, 0.36, 1);
}
</style>
