<script setup>
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  pageNum: { type: Number, default: 1 },
  pages: { type: Number, default: 0 },
  total: { type: Number, default: 0 },
  pageSize: { type: Number, default: 10 },
  sizes: { type: Array, default: () => [10, 20, 50] },
})
const emit = defineEmits(['change', 'size'])

/** 页码窗口：首页、尾页、当前页前后各一页，其余折叠成省略号 */
const window = computed(() => {
  const last = props.pages
  const current = props.pageNum
  if (last <= 1) return last === 1 ? [1] : []
  const set = new Set([1, last, current, current - 1, current + 1])
  const nums = [...set].filter((n) => n >= 1 && n <= last).sort((a, b) => a - b)
  const out = []
  nums.forEach((n, i) => {
    if (i > 0 && n - nums[i - 1] > 1) out.push('…')
    out.push(n)
  })
  return out
})

const from = computed(() => (props.total === 0 ? 0 : (props.pageNum - 1) * props.pageSize + 1))
const to = computed(() => Math.min(props.pageNum * props.pageSize, props.total))

const go = (n) => {
  if (n === '…' || n === props.pageNum) return
  emit('change', n)
}
</script>

<template>
  <div class="pager">
    <span class="pager-info">
      共 <strong>{{ total }}</strong> 条<template v-if="total"> · {{ from }}–{{ to }}</template>
    </span>
    <div class="pager-right">
      <label class="pager-size">
        <select class="select select-mini" :value="pageSize" @change="emit('size', Number($event.target.value))">
          <option v-for="s in sizes" :key="s" :value="s">{{ s }} 条/页</option>
        </select>
      </label>
      <div class="pager-nav">
        <button class="page-btn" :disabled="pageNum <= 1" @click="go(pageNum - 1)" aria-label="上一页">
          <AppIcon name="chevronRight" :size="14" class="flip" />
        </button>
        <template v-for="(n, i) in window" :key="`${n}-${i}`">
          <span v-if="n === '…'" class="page-gap">…</span>
          <button
            v-else
            class="page-btn"
            :class="{ 'is-active': n === pageNum }"
            :disabled="n === pageNum"
            @click="go(n)"
          >
            {{ n }}
          </button>
        </template>
        <button class="page-btn" :disabled="pageNum >= pages" @click="go(pageNum + 1)" aria-label="下一页">
          <AppIcon name="chevronRight" :size="14" />
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-top: 1px solid var(--line-soft);
}
.pager-info {
  font-size: 12.5px;
  color: var(--muted);
}
.pager-info strong {
  color: var(--ink-2);
  font-weight: 600;
}
.pager-right {
  display: flex;
  align-items: center;
  gap: 10px;
}
.select-mini {
  height: 30px;
  width: auto;
  padding: 0 28px 0 9px;
  font-size: 12px;
  border-radius: 8px;
  background-position: right 8px center;
}
.pager-nav {
  display: flex;
  align-items: center;
  gap: 3px;
}
.page-btn {
  min-width: 30px;
  height: 30px;
  padding: 0 7px;
  border-radius: 8px;
  border: 1px solid transparent;
  font-size: 12.5px;
  color: var(--ink-2);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: background 0.15s ease, border-color 0.15s ease;
}
.page-btn:hover:not(:disabled):not(.is-active) {
  background: var(--surface-3);
}
.page-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
.page-btn.is-active {
  background: var(--primary);
  color: #fff;
  font-weight: 600;
  opacity: 1;
}
.page-gap {
  padding: 0 2px;
  color: var(--muted-2);
  font-size: 12px;
}
.flip {
  transform: rotate(180deg);
}
</style>
