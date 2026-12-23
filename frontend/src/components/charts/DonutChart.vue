<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  items: { type: Array, default: () => [] },
  size: { type: Number, default: 168 },
  thickness: { type: Number, default: 20 },
  centerLabel: { type: String, default: '合计' },
  unit: { type: String, default: '人' },
})

const PALETTE = ['#0f766e', '#2c62b8', '#a96a15', '#bf3f38', '#6b7f76', '#7d67b8', '#3f8f7a', '#b06a5a']

const hover = ref(-1)

const total = computed(() => props.items.reduce((sum, it) => sum + (Number(it.value) || 0), 0))

const radius = computed(() => (props.size - props.thickness) / 2)
const circumference = computed(() => 2 * Math.PI * radius.value)

const segments = computed(() => {
  if (!total.value) return []
  let offset = 0
  return props.items.map((item, index) => {
    const value = Number(item.value) || 0
    const length = (value / total.value) * circumference.value
    const seg = {
      name: item.name || '未分类',
      value,
      percent: total.value ? Math.round((value / total.value) * 1000) / 10 : 0,
      color: PALETTE[index % PALETTE.length],
      dasharray: `${Math.max(length - 1.5, 0)} ${circumference.value - Math.max(length - 1.5, 0)}`,
      dashoffset: -offset,
    }
    offset += length
    return seg
  })
})
</script>

<template>
  <div class="donut">
    <div class="donut-chart" :style="{ width: `${size}px`, height: `${size}px` }">
      <svg :viewBox="`0 0 ${size} ${size}`" :width="size" :height="size">
        <circle
          :cx="size / 2"
          :cy="size / 2"
          :r="radius"
          fill="none"
          stroke="var(--surface-3)"
          :stroke-width="thickness"
        />
        <circle
          v-for="(seg, i) in segments"
          :key="seg.name"
          :cx="size / 2"
          :cy="size / 2"
          :r="radius"
          fill="none"
          :stroke="seg.color"
          :stroke-width="hover === i ? thickness + 4 : thickness"
          :stroke-dasharray="seg.dasharray"
          :stroke-dashoffset="seg.dashoffset"
          stroke-linecap="butt"
          :transform="`rotate(-90 ${size / 2} ${size / 2})`"
          class="seg"
          :class="{ 'is-dim': hover >= 0 && hover !== i }"
          @mouseenter="hover = i"
          @mouseleave="hover = -1"
        />
      </svg>
      <div class="donut-center">
        <span class="donut-value">{{ total }}</span>
        <span class="donut-label">{{ hover >= 0 ? segments[hover]?.name : centerLabel }}</span>
      </div>
    </div>

    <ul class="legend">
      <li
        v-for="(seg, i) in segments"
        :key="seg.name"
        class="legend-item"
        :class="{ 'is-hover': hover === i }"
        @mouseenter="hover = i"
        @mouseleave="hover = -1"
      >
        <span class="legend-dot" :style="{ background: seg.color }" />
        <span class="legend-name">{{ seg.name }}</span>
        <span class="legend-value">{{ seg.value }}<em>{{ unit }}</em></span>
        <span class="legend-percent">{{ seg.percent }}%</span>
      </li>
      <li v-if="!segments.length" class="legend-empty">暂无数据</li>
    </ul>
  </div>
</template>

<style scoped>
.donut {
  display: flex;
  align-items: center;
  gap: 22px;
  flex-wrap: wrap;
}
.donut-chart {
  position: relative;
  flex: none;
}
.seg {
  transition: stroke-width 0.15s ease, opacity 0.15s ease;
  cursor: default;
}
.seg.is-dim {
  opacity: 0.35;
}
.donut-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  pointer-events: none;
  gap: 1px;
}
.donut-value {
  font-family: var(--font-display);
  font-size: 26px;
  font-weight: 600;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
  color: var(--ink);
}
.donut-label {
  font-size: 11px;
  color: var(--muted);
  max-width: 84px;
  text-align: center;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.legend {
  list-style: none;
  margin: 0;
  padding: 0;
  flex: 1;
  min-width: 160px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.legend-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  padding: 2px 0;
  border-radius: 6px;
}
.legend-item.is-hover .legend-name {
  color: var(--ink);
}
.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 2px;
  flex: none;
}
.legend-name {
  flex: 1;
  min-width: 0;
  color: var(--ink-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.legend-value {
  font-variant-numeric: tabular-nums;
  color: var(--ink-2);
  font-weight: 500;
}
.legend-value em {
  font-style: normal;
  font-size: 10px;
  color: var(--muted-2);
  margin-left: 1px;
}
.legend-percent {
  width: 44px;
  text-align: right;
  color: var(--muted);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}
.legend-empty {
  font-size: 12.5px;
  color: var(--muted-2);
}
</style>
