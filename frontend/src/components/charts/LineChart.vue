<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  /** [{ label, value }] */
  points: { type: Array, default: () => [] },
  height: { type: Number, default: 220 },
  color: { type: String, default: '#0f766e' },
  unit: { type: String, default: '' },
  showDots: { type: Boolean, default: true },
})

const PAD = { l: 34, r: 16, t: 16, b: 28 }

const wrap = ref(null)
const width = ref(760)
const hover = ref(-1)
let observer = null

onMounted(() => {
  if (!wrap.value) return
  width.value = wrap.value.clientWidth || 760
  // SVG 按像素 1:1 绘制，避免用 preserveAspectRatio="none" 把文字拉扁
  observer = new ResizeObserver((entries) => {
    const w = entries[0]?.contentRect?.width
    if (w) width.value = w
  })
  observer.observe(wrap.value)
})

onBeforeUnmount(() => observer?.disconnect())

const values = computed(() => props.points.map((p) => Number(p.value) || 0))
const count = computed(() => props.points.length)

/** Y 轴上限取整到 1 / 2 / 5 × 10^n，避免刻度出现 3.7 这种数字 */
const maxValue = computed(() => {
  const raw = Math.max(...values.value, 1)
  const exp = Math.pow(10, Math.floor(Math.log10(raw)))
  const base = raw / exp
  const nice = base <= 1 ? 1 : base <= 2 ? 2 : base <= 5 ? 5 : 10
  return nice * exp
})

const innerW = computed(() => Math.max(40, width.value - PAD.l - PAD.r))
const innerH = computed(() => Math.max(40, props.height - PAD.t - PAD.b))

const xAt = (i) => {
  if (count.value <= 1) return PAD.l + innerW.value / 2
  return PAD.l + (i * innerW.value) / (count.value - 1)
}
const yAt = (v) => PAD.t + innerH.value - (v / maxValue.value) * innerH.value

const linePath = computed(() => {
  const pts = values.value
  if (!pts.length) return ''
  if (pts.length === 1) return `M ${xAt(0)} ${yAt(pts[0])}`
  let d = `M ${xAt(0)} ${yAt(pts[0])}`
  for (let i = 1; i < pts.length; i += 1) {
    const x0 = xAt(i - 1)
    const x1 = xAt(i)
    const mid = (x0 + x1) / 2
    d += ` C ${mid} ${yAt(pts[i - 1])}, ${mid} ${yAt(pts[i])}, ${x1} ${yAt(pts[i])}`
  }
  return d
})

const areaPath = computed(() => {
  if (!values.value.length) return ''
  const bottom = PAD.t + innerH.value
  return `${linePath.value} L ${xAt(count.value - 1)} ${bottom} L ${xAt(0)} ${bottom} Z`
})

const gridLines = computed(() => {
  // 小数值（比如每天 1 个新患者）用 0.25 的等分会算出 0,0,1,1,1 这种重复刻度，
  // 所以刻度步长单独取一个「整数化的好看值」，保证相邻刻度不重复。
  const max = maxValue.value
  const raw = max / 4
  const exp = Math.pow(10, Math.floor(Math.log10(Math.max(raw, 0.0001))))
  const base = raw / exp
  const nice = base <= 1 ? 1 : base <= 2 ? 2 : base <= 5 ? 5 : 10
  const step = Math.max(1, Math.round(nice * exp))
  const ticks = []
  for (let v = 0; v <= max; v += step) ticks.push(v)
  if (ticks[ticks.length - 1] !== max) ticks.push(max)
  return ticks.map((v) => ({ y: yAt(v), label: v }))
})

/** X 轴标签太密就抽稀，保证至少留出 ~60px 间距 */
const labelStep = computed(() => Math.max(1, Math.ceil(count.value / Math.max(3, innerW.value / 70))))

const hoverPoint = computed(() => {
  if (hover.value < 0 || hover.value >= count.value) return null
  const i = hover.value
  return {
    x: xAt(i),
    y: yAt(values.value[i]),
    value: values.value[i],
    label: props.points[i].label,
    left: (xAt(i) / width.value) * 100,
  }
})

const gradId = `lg-${Math.random().toString(36).slice(2, 8)}`
</script>

<template>
  <div ref="wrap" class="chart-wrap" :style="{ height: `${height}px` }">
    <svg
      :viewBox="`0 0 ${width} ${height}`"
      :width="width"
      :height="height"
      class="chart"
      role="img"
    >
      <defs>
        <linearGradient :id="gradId" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" :stop-color="color" stop-opacity="0.18" />
          <stop offset="100%" :stop-color="color" stop-opacity="0" />
        </linearGradient>
      </defs>

      <g class="grid">
        <line
          v-for="g in gridLines"
          :key="`g-${g.y}`"
          :x1="PAD.l"
          :x2="width - PAD.r"
          :y1="g.y"
          :y2="g.y"
          stroke="currentColor"
          stroke-width="1"
          stroke-dasharray="3 5"
        />
      </g>

      <g class="axis-y">
        <text
          v-for="g in gridLines"
          :key="`t-${g.y}`"
          :x="PAD.l - 8"
          :y="g.y + 4"
          text-anchor="end"
          font-size="10"
          fill="currentColor"
        >
          {{ g.label }}
        </text>
      </g>

      <path :d="areaPath" :fill="`url(#${gradId})`" stroke="none" />
      <path
        :d="linePath"
        fill="none"
        :stroke="color"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      />

      <g v-if="showDots" class="dots">
        <circle
          v-for="(v, i) in values"
          :key="`d-${i}`"
          :cx="xAt(i)"
          :cy="yAt(v)"
          r="2.6"
          :fill="hover === i ? color : '#fff'"
          :stroke="color"
          stroke-width="1.6"
        />
      </g>

      <line
        v-if="hoverPoint"
        :x1="hoverPoint.x"
        :x2="hoverPoint.x"
        :y1="PAD.t"
        :y2="PAD.t + innerH"
        :stroke="color"
        stroke-width="1"
        stroke-dasharray="2 4"
        opacity="0.5"
      />

      <g class="x-labels">
        <template v-for="(p, i) in points" :key="`x-${i}`">
          <text
            v-if="i % labelStep === 0 || i === points.length - 1"
            :x="xAt(i)"
            :y="height - 8"
            text-anchor="middle"
            font-size="10"
            fill="currentColor"
          >
            {{ p.label }}
          </text>
        </template>
      </g>

      <!-- 悬浮热区：整列可响应，不用精确瞄准圆点 -->
      <g class="hit">
        <rect
          v-for="(p, i) in points"
          :key="`h-${i}`"
          :x="xAt(i) - innerW / Math.max(1, count * 2)"
          :y="PAD.t"
          :width="innerW / Math.max(1, count)"
          :height="innerH"
          fill="transparent"
          @mouseenter="hover = i"
          @mouseleave="hover = -1"
        />
      </g>
    </svg>

    <div v-if="hoverPoint" class="tip" :style="{ left: `${hoverPoint.left}%` }">
      <span class="tip-label">{{ hoverPoint.label }}</span>
      <span class="tip-value">{{ hoverPoint.value }}<em>{{ unit }}</em></span>
    </div>

    <div v-if="!points.length" class="chart-empty">暂无数据</div>
  </div>
</template>

<style scoped>
.chart-wrap {
  position: relative;
  width: 100%;
  color: var(--muted-2);
}
.chart {
  display: block;
  overflow: visible;
}
.tip {
  position: absolute;
  top: 0;
  transform: translateX(-50%);
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding: 6px 9px;
  border-radius: 8px;
  background: var(--ink);
  color: #fff;
  box-shadow: var(--shadow-md);
  pointer-events: none;
  white-space: nowrap;
}
.tip-label {
  font-size: 10px;
  opacity: 0.7;
}
.tip-value {
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.tip-value em {
  font-style: normal;
  font-size: 10px;
  font-weight: 400;
  margin-left: 2px;
  opacity: 0.7;
}
.chart-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12.5px;
  color: var(--muted-2);
}
</style>
