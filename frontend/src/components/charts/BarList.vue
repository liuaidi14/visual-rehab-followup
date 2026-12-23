<script setup>
import { computed } from 'vue'

const props = defineProps({
  items: { type: Array, default: () => [] },
  unit: { type: String, default: '次' },
  color: { type: String, default: '#0f766e' },
})

const max = computed(() => Math.max(...props.items.map((i) => Number(i.value) || 0), 1))
</script>

<template>
  <div class="bars">
    <div v-for="item in items" :key="item.name" class="bar-row">
      <span class="bar-name" :title="item.name">{{ item.name }}</span>
      <span class="bar-track">
        <span
          class="bar-fill"
          :style="{
            width: `${Math.max(2, ((Number(item.value) || 0) / max) * 100)}%`,
            background: item.color || color,
          }"
        />
      </span>
      <span class="bar-value">{{ item.value }}<em>{{ unit }}</em></span>
    </div>
    <div v-if="!items.length" class="bars-empty">暂无数据</div>
  </div>
</template>

<style scoped>
.bars {
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.bar-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.bar-name {
  width: 72px;
  flex: none;
  font-size: 12.5px;
  color: var(--ink-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bar-track {
  flex: 1;
  height: 8px;
  border-radius: 99px;
  background: var(--surface-3);
  overflow: hidden;
}
.bar-fill {
  display: block;
  height: 100%;
  border-radius: 99px;
  transition: width 0.5s cubic-bezier(0.22, 1, 0.36, 1);
  opacity: 0.9;
}
.bar-value {
  width: 46px;
  text-align: right;
  font-size: 12.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--ink-2);
}
.bar-value em {
  font-style: normal;
  font-size: 10px;
  font-weight: 400;
  color: var(--muted-2);
  margin-left: 1px;
}
.bars-empty {
  padding: 24px 0;
  text-align: center;
  font-size: 12.5px;
  color: var(--muted-2);
}
</style>
