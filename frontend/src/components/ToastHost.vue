<script setup>
import AppIcon from './AppIcon.vue'
import { toasts, dismissToast } from '../stores/toast'

const ICON = {
  success: 'checkCircle',
  error: 'alert',
  warning: 'alert',
  info: 'info',
}
</script>

<template>
  <div class="toast-host" aria-live="polite">
    <TransitionGroup name="toast">
      <div v-for="item in toasts" :key="item.id" class="toast" :class="`toast-${item.type}`">
        <span class="toast-icon">
          <AppIcon :name="ICON[item.type] || 'info'" :size="17" />
        </span>
        <div class="toast-body">
          <div v-if="item.title" class="toast-title">{{ item.title }}</div>
          <div class="toast-msg">{{ item.message }}</div>
        </div>
        <button class="toast-close" @click="dismissToast(item.id)" aria-label="关闭">
          <AppIcon name="close" :size="14" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.toast-host {
  position: fixed;
  top: 18px;
  right: 18px;
  z-index: 3000;
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: min(380px, calc(100vw - 36px));
  pointer-events: none;
}

.toast {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 12px 12px 13px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: var(--shadow-md);
  pointer-events: auto;
}

.toast-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 7px;
  flex: none;
  background: var(--surface-3);
  color: var(--muted);
  margin-top: 1px;
}
.toast-success .toast-icon {
  background: var(--primary-soft);
  color: var(--primary);
}
.toast-error .toast-icon {
  background: var(--crisis-soft);
  color: var(--crisis);
}
.toast-warning .toast-icon {
  background: var(--warn-soft);
  color: var(--warn);
}

.toast-body {
  flex: 1;
  min-width: 0;
}
.toast-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 2px;
}
.toast-msg {
  font-size: 13px;
  color: var(--ink-2);
  line-height: 1.55;
  word-break: break-word;
}

.toast-close {
  color: var(--muted-2);
  display: flex;
  padding: 3px;
  border-radius: 5px;
  flex: none;
}
.toast-close:hover {
  color: var(--ink);
  background: var(--surface-3);
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(0.98);
}
.toast-enter-active,
.toast-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}
.toast-move {
  transition: transform 0.22s ease;
}
</style>
