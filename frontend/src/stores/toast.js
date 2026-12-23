import { reactive } from 'vue'

let seq = 0
export const toasts = reactive([])

export function dismissToast(id) {
  const index = toasts.findIndex((t) => t.id === id)
  if (index !== -1) toasts.splice(index, 1)
}

/**
 * @param {string} message
 * @param {'success'|'error'|'info'|'warning'} type
 * @param {{ title?: string, duration?: number }} [options]
 */
export function toast(message, type = 'info', options = {}) {
  const id = ++seq
  const item = {
    id,
    message,
    type,
    title: options.title || '',
    action: options.action || null,
  }
  toasts.push(item)
  const duration = options.duration ?? (type === 'error' ? 6000 : 4200)
  if (duration > 0) {
    setTimeout(() => dismissToast(id), duration)
  }
  return id
}

toast.success = (msg, options) => toast(msg, 'success', options)
toast.error = (msg, options) => toast(msg, 'error', options)
toast.info = (msg, options) => toast(msg, 'info', options)
toast.warning = (msg, options) => toast(msg, 'warning', options)
