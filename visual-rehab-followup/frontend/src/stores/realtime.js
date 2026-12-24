import { reactive } from 'vue'

/**
 * 工作台实时推送客户端。
 *
 * 后端只推「发生了什么」（alert / ai_transfer / todo_refresh），不推完整待办列表，
 * 所以页面收到事件后自己重新拉一次 /workbench/todo，避免两套聚合口径。
 */
export const rt = reactive({
  status: 'idle', // idle | connecting | connected | reconnecting | offline | disabled
  userId: null,
  role: null,
  onlineUsers: null,
  onlineSessions: null,
  lastEventAt: 0,
  attempts: 0,
  events: [],
})

const listeners = new Set()
let socket = null
let pingTimer = null
let watchdogTimer = null
let retryTimer = null
let attempts = 0
let currentToken = ''
let manualClose = false
let seq = 0

export function onRealtime(handler) {
  listeners.add(handler)
  return () => listeners.delete(handler)
}

function emit(type, payload) {
  listeners.forEach((fn) => {
    try {
      fn(type, payload)
    } catch (e) {
      console.error('[realtime] listener error', e)
    }
  })
}

function pushEvent(event, data) {
  rt.events.unshift({ id: ++seq, event, data, at: Date.now() })
  if (rt.events.length > 24) rt.events.length = 24
  rt.lastEventAt = Date.now()
}

export function connectRealtime(token) {
  if (!token) return
  currentToken = token
  manualClose = false
  attempts = 0
  open()
}

export function disconnectRealtime() {
  manualClose = true
  clearTimeout(retryTimer)
  teardown()
  rt.status = 'idle'
  rt.onlineUsers = null
  rt.onlineSessions = null
  rt.events = []
}

function teardown() {
  clearInterval(pingTimer)
  clearInterval(watchdogTimer)
  pingTimer = null
  watchdogTimer = null
  if (socket) {
    socket.onopen = null
    socket.onmessage = null
    socket.onclose = null
    socket.onerror = null
    try {
      socket.close()
    } catch {
      /* 已断开 */
    }
    socket = null
  }
}

function scheduleRetry() {
  if (manualClose || !currentToken) return
  attempts += 1
  rt.attempts = attempts
  rt.status = 'reconnecting'
  // 1s, 2s, 4s, 8s, 15s 封顶，避免后端重启时把日志刷爆
  const delay = Math.min(1000 * 2 ** (attempts - 1), 15000)
  clearTimeout(retryTimer)
  retryTimer = setTimeout(open, delay)
}

function open() {
  clearTimeout(retryTimer)
  teardown()

  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const base = import.meta.env.VITE_WS_BASE || `${proto}//${window.location.host}`
  const url = `${base}/ws/workbench?token=${encodeURIComponent(currentToken)}`

  rt.status = attempts === 0 ? 'connecting' : 'reconnecting'
  try {
    socket = new WebSocket(url)
  } catch {
    scheduleRetry()
    return
  }

  socket.onopen = () => {
    attempts = 0
    rt.attempts = 0
    rt.status = 'connected'
    startPing()
    emit('status', rt.status)
  }

  socket.onmessage = (message) => {
    let payload
    try {
      payload = JSON.parse(message.data)
    } catch {
      return
    }
    touchWatchdog()
    const event = payload?.event

    if (event === 'connected') {
      rt.status = 'connected'
      rt.userId = payload.data?.userId ?? null
      rt.role = payload.data?.role ?? null
      emit('connected', payload.data)
      return
    }
    if (event === 'pong') {
      emit('pong', payload.data)
      return
    }

    pushEvent(event, payload.data)
    emit(event, payload.data)
    emit('any', { event, data: payload.data, ts: payload.ts })
  }

  socket.onclose = () => {
    clearInterval(pingTimer)
    clearInterval(watchdogTimer)
    if (manualClose) {
      rt.status = 'idle'
      return
    }
    rt.status = 'offline'
    emit('status', rt.status)
    scheduleRetry()
  }

  socket.onerror = () => {
    // onclose 会紧跟着触发，这里不重复处理
  }
}

function startPing() {
  clearInterval(pingTimer)
  pingTimer = setInterval(() => {
    if (socket?.readyState === WebSocket.OPEN) {
      socket.send(JSON.stringify({ type: 'ping' }))
    }
  }, 25_000)
  touchWatchdog()
}

/** 70 秒没收到任何服务端消息就主动重连，防止中间网络设备把长连接静默掐断 */
function touchWatchdog() {
  clearTimeout(watchdogTimer)
  watchdogTimer = setTimeout(() => {
    if (socket) {
      try {
        socket.close()
      } catch {
        /* ignore */
      }
    }
  }, 70_000)
}
