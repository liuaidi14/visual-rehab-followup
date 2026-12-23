<script setup>
import { onBeforeUnmount, watch } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  open: { type: Boolean, default: false },
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  width: { type: String, default: '640px' },
})
const emit = defineEmits(['close'])

function onKeydown(event) {
  if (event.key === 'Escape' && props.open) emit('close')
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      document.body.style.overflow = 'hidden'
      window.addEventListener('keydown', onKeydown)
    } else {
      document.body.style.overflow = ''
      window.removeEventListener('keydown', onKeydown)
    }
  }
)

onBeforeUnmount(() => {
  document.body.style.overflow = ''
  window.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <Teleport to="body">
    <Transition name="drawer">
      <div v-if="open" class="drawer-layer">
        <div class="drawer-mask" @click="emit('close')" />
        <aside class="drawer" :style="{ width }" role="dialog" aria-modal="true">
          <header class="drawer-head">
            <div class="drawer-titles">
              <h3>{{ title }}</h3>
              <p v-if="subtitle">{{ subtitle }}</p>
            </div>
            <div class="drawer-actions">
              <slot name="actions" />
              <button class="icon-btn" aria-label="关闭" @click="emit('close')">
                <AppIcon name="close" :size="16" />
              </button>
            </div>
          </header>
          <div class="drawer-body">
            <slot />
          </div>
          <footer v-if="$slots.footer" class="drawer-foot">
            <slot name="footer" />
          </footer>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.drawer-layer {
  position: fixed;
  inset: 0;
  z-index: 1500;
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
  height: 100%;
  max-width: 100vw;
  display: flex;
  flex-direction: column;
  background: var(--surface);
  box-shadow: -24px 0 64px -32px rgba(23, 33, 29, 0.5);
}

.drawer-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 17px 20px 14px;
  border-bottom: 1px solid var(--line-soft);
}
.drawer-titles {
  flex: 1;
  min-width: 0;
}
.drawer-titles h3 {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.01em;
}
.drawer-titles p {
  margin-top: 3px;
  font-size: 12px;
  color: var(--muted);
  line-height: 1.6;
}
.drawer-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
}

.drawer-body {
  flex: 1;
  overflow-y: auto;
  padding: 18px 20px 24px;
}
.drawer-foot {
  display: flex;
  justify-content: flex-end;
  gap: 9px;
  padding: 12px 20px;
  border-top: 1px solid var(--line-soft);
  background: var(--surface-2);
}

.drawer-enter-active,
.drawer-leave-active {
  transition: opacity 0.2s ease;
}
.drawer-enter-active .drawer,
.drawer-leave-active .drawer {
  transition: transform 0.26s cubic-bezier(0.22, 1, 0.36, 1);
}
.drawer-enter-from,
.drawer-leave-to {
  opacity: 0;
}
.drawer-enter-from .drawer,
.drawer-leave-to .drawer {
  transform: translateX(24px);
}
</style>
