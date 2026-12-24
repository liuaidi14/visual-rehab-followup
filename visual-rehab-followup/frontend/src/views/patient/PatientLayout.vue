<script setup>
import { computed } from 'vue'
import { RouterView, RouterLink, useRoute } from 'vue-router'
import AppIcon from '../../components/AppIcon.vue'

const route = useRoute()

const tabs = [
  { to: '/m/home', label: '首页', icon: 'heart' },
  { to: '/m/records', label: '记录', icon: 'fileText' },
  { to: '/m/scales', label: '自评', icon: 'clipboard' },
  { to: '/m/me', label: '我的', icon: 'users' },
]

const activePath = computed(() => route.path)
</script>

<template>
  <div class="m-app">
    <main class="m-body">
      <RouterView v-slot="{ Component }">
        <transition name="m-fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </RouterView>
    </main>

    <nav class="m-tabs">
      <RouterLink
        v-for="tab in tabs"
        :key="tab.to"
        :to="tab.to"
        class="m-tab"
        :class="{ 'is-active': activePath.startsWith(tab.to) }"
      >
        <AppIcon :name="tab.icon" :size="20" />
        <span>{{ tab.label }}</span>
      </RouterLink>
    </nav>
  </div>
</template>

<style scoped>
.m-app {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  max-width: 480px;
  margin: 0 auto;
  background: var(--bg);
  position: relative;
}

.m-body {
  flex: 1;
  padding: 18px 16px calc(76px + env(safe-area-inset-bottom));
  min-height: 0;
}

.m-tabs {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  z-index: 20;
  display: flex;
  max-width: 480px;
  margin: 0 auto;
  padding: 6px 8px calc(6px + env(safe-area-inset-bottom));
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(12px);
  border-top: 1px solid var(--line);
}

.m-tab {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 6px 0 4px;
  border-radius: 12px;
  color: var(--muted);
  text-decoration: none;
  font-size: 11px;
  font-weight: 500;
  transition: color 0.16s ease, background 0.16s ease;
}

.m-tab.is-active {
  color: var(--primary);
  background: var(--primary-soft);
}

.m-fade-enter-active,
.m-fade-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}
.m-fade-enter-from {
  opacity: 0;
  transform: translateY(6px);
}
.m-fade-leave-to {
  opacity: 0;
}

@media (min-width: 520px) {
  .m-app {
    box-shadow: var(--shadow-md);
    border-left: 1px solid var(--line);
    border-right: 1px solid var(--line);
  }
}
</style>
