import { session, clearSession } from '../stores/session'

/**
 * 开发环境走 vite 代理 /api -> http://localhost:8080
 * 生产环境可把前端产物丢给 nginx，同样把 /api 反代到后端，前端代码不用改
 */
export const API_BASE = import.meta.env.VITE_API_BASE || '/api'

export class ApiError extends Error {
  constructor(message, code) {
    super(message)
    this.name = 'ApiError'
    this.code = code
  }
}

function handleUnauthorized() {
  clearSession()
  const here = window.location.pathname + window.location.search
  if (!here.startsWith('/login')) {
    window.location.replace(`/login?redirect=${encodeURIComponent(here)}`)
  }
}

async function request(path, { method = 'GET', body, params, signal } = {}) {
  const url = new URL(`${API_BASE}${path}`, window.location.origin)
  if (params) {
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        url.searchParams.set(key, value)
      }
    })
  }

  const headers = {}
  if (session.token) headers.Authorization = `Bearer ${session.token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'

  let res
  try {
    res = await fetch(url, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    })
  } catch (e) {
    if (e.name === 'AbortError') throw e
    throw new ApiError('网络连接失败，请检查后端服务是否已启动', 0)
  }

  if (res.status === 401) {
    handleUnauthorized()
    throw new ApiError('登录已过期，请重新登录', 401)
  }

  let payload = null
  const text = await res.text()
  if (text) {
    try {
      payload = JSON.parse(text)
    } catch {
      payload = null
    }
  }

  if (!res.ok) {
    throw new ApiError(payload?.msg || `请求失败（HTTP ${res.status}）`, res.status)
  }
  if (payload && payload.code !== undefined && payload.code !== 200) {
    throw new ApiError(payload.msg || '操作失败', payload.code)
  }
  return payload?.data
}

/**
 * 上传单个文件（multipart/form-data）。
 * 注意不要手动设置 Content-Type，浏览器要自己带 boundary。
 */
export async function uploadFile(path, file, fields = {}) {
  const url = new URL(`${API_BASE}${path}`, window.location.origin)
  Object.entries(fields).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, v)
  })
  const body = new FormData()
  body.append('file', file)
  const res = await fetch(url, {
    method: 'POST',
    headers: session.token ? { Authorization: `Bearer ${session.token}` } : {},
    body,
  })
  if (res.status === 401) {
    handleUnauthorized()
    throw new ApiError('登录已过期，请重新登录', 401)
  }
  let payload = null
  try {
    payload = await res.json()
  } catch {
    payload = null
  }
  if (!res.ok || (payload && payload.code !== undefined && payload.code !== 200)) {
    throw new ApiError(payload?.msg || `上传失败（HTTP ${res.status}）`, res.status)
  }
  return payload?.data
}

export const http = {
  get: (path, params, options) => request(path, { ...options, method: 'GET', params }),
  post: (path, body, options) => request(path, { ...options, method: 'POST', body }),
  put: (path, body, options) => request(path, { ...options, method: 'PUT', body }),
  del: (path, options) => request(path, { ...options, method: 'DELETE' }),
}

/**
 * 带鉴权下载文件（CSV 等），后端返回流而不是 JSON，所以单独走一条通道。
 * 文件名优先取 Content-Disposition，拿不到就用兜底名。
 */
export async function downloadFile(path, { params, filename = 'download.csv' } = {}) {
  const url = new URL(`${API_BASE}${path}`, window.location.origin)
  if (params) {
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') url.searchParams.set(key, value)
    })
  }
  const res = await fetch(url, {
    headers: session.token ? { Authorization: `Bearer ${session.token}` } : {},
  })
  if (res.status === 401) {
    handleUnauthorized()
    throw new ApiError('登录已过期，请重新登录', 401)
  }
  if (!res.ok) {
    let msg = `下载失败（HTTP ${res.status}）`
    try {
      const data = JSON.parse(await res.text())
      if (data?.msg) msg = data.msg
    } catch {
      /* 非 JSON 就沿用默认文案 */
    }
    throw new ApiError(msg, res.status)
  }
  const disposition = res.headers.get('Content-Disposition') || ''
  const matched = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(disposition)
  const name = matched ? decodeURIComponent(matched[1]) : filename
  const blob = await res.blob()
  const href = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = href
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(href), 2000)
  return name
}

/**
 * SSE 流式对话。
 *
 * EventSource 只支持 GET，而后端 /ai/chat/stream 是 POST + JSON body，
 * 所以这里用 fetch + ReadableStream 手工解析 SSE 帧。
 */
export async function streamChat(payload, { onMeta, onDelta, onDone, onError, signal }) {
  const url = `${API_BASE}/ai/chat/stream`
  let res
  try {
    res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(session.token ? { Authorization: `Bearer ${session.token}` } : {}),
      },
      body: JSON.stringify(payload),
      signal,
    })
  } catch (e) {
    if (e.name === 'AbortError') throw e
    throw new ApiError('网络连接失败，无法建立流式对话', 0)
  }

  if (res.status === 401) {
    handleUnauthorized()
    throw new ApiError('登录已过期，请重新登录', 401)
  }
  if (!res.ok || !res.body) {
    let msg = `流式请求失败（HTTP ${res.status}）`
    try {
      const text = await res.text()
      const parsed = JSON.parse(text)
      if (parsed?.msg) msg = parsed.msg
    } catch {
      /* 忽略解析失败，用默认文案 */
    }
    throw new ApiError(msg, res.status)
  }

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let settled = false

  const dispatch = (frame) => {
    let event = 'message'
    const dataLines = []
    for (const rawLine of frame.split('\n')) {
      const line = rawLine.replace(/\r$/, '')
      if (line.startsWith('event:')) event = line.slice(6).trim()
      else if (line.startsWith('data:')) dataLines.push(line.slice(5).trimStart())
    }
    if (!dataLines.length) return

    let data
    try {
      data = JSON.parse(dataLines.join('\n'))
    } catch {
      data = { text: dataLines.join('\n') }
    }

    if (event === 'meta') onMeta?.(data)
    else if (event === 'delta') onDelta?.(data.text ?? '')
    else if (event === 'done') {
      settled = true
      onDone?.(data)
    } else if (event === 'error') {
      settled = true
      onError?.(data.message || '生成回复失败')
    }
  }

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      // SSE 以空行分帧，兼容 \r\n\r\n
      buffer = buffer.replace(/\r\n/g, '\n')
      let index
      while ((index = buffer.indexOf('\n\n')) !== -1) {
        const frame = buffer.slice(0, index)
        buffer = buffer.slice(index + 2)
        if (frame.trim()) dispatch(frame)
      }
    }
    // 流提前结束但没收到 done（例如服务端异常中断）
    if (!settled) onError?.('连接已中断，回复可能不完整')
  } finally {
    reader.cancel().catch(() => {})
  }
}
