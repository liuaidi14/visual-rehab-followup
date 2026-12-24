<script setup>
import { computed, onMounted, ref } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import LineChart from '../components/charts/LineChart.vue'
import DonutChart from '../components/charts/DonutChart.vue'
import BarList from '../components/charts/BarList.vue'
import { dashboardApi } from '../lib/api'
import { toast } from '../stores/toast'
import { monthDay, regionLabel } from '../lib/format'
import { isRegionManager, session } from '../stores/session'

const overview = ref(null)
const disease = ref([])
const followupType = ref([])
const rank = ref([])
const hospitals = ref([])
const trend = ref([])
const patientTrend = ref([])
const loading = ref(true)
const days = ref(7)

const cards = computed(() => {
  const o = overview.value || {}
  return [
    { key: 'patients', label: '患者总数', value: o.totalPatients, unit: '人', icon: 'users', hint: `今日新增 ${o.todayNewPatients ?? 0} · 本月 ${o.monthNewPatients ?? 0}`, to: '/patients' },
    { key: 'followups', label: '随访总量', value: o.monthFollowups, unit: '次', icon: 'phone', hint: `今日 ${o.todayFollowups ?? 0} 次`, to: '/followups' },
    { key: 'pending', label: '待随访患者', value: o.pendingPatients, unit: '人', icon: 'clock', hint: '含随访中', to: '/patients' },
    { key: 'warning', label: '流失预警', value: o.warningPatients, unit: '人', icon: 'alert', tone: 'is-danger', hint: '需优先介入', to: '/patients' },
    { key: 'alerts', label: '未处理预警', value: o.unhandledAlerts, unit: '条', icon: 'bell', tone: 'is-warn', hint: '点进预警中心处理', to: '/alerts' },
    { key: 'completion', label: '随访完成率', value: o.followupCompletionRate, unit: '%', icon: 'checkCircle', hint: `本月 ${o.monthPlanDone ?? 0} / ${o.monthPlanTotal ?? 0} 个计划`, to: '/followups' },
    { key: 'trainRate', label: '平均训练完成度', value: o.avgCompletionRate, unit: '%', icon: 'activity', hint: '本月随访记录均值' },
    { key: 'closed', label: '已结案', value: o.closedPatients, unit: '人', icon: 'check', hint: `在管 ${o.onTrackPatients ?? 0} · 已流失 ${o.lostPatients ?? 0}`, to: '/patients' },
    { key: 'medical', label: '累计病历', value: o.totalMedicalRecords, unit: '份', icon: 'fileText', hint: `活跃顾问 ${o.activeConsultants ?? 0} 人` },
  ]
})

const followupPoints = computed(() => trend.value.map((p) => ({ label: monthDay(p.date), value: Number(p.count || 0) })))
const patientPoints = computed(() => patientTrend.value.map((p) => ({ label: monthDay(p.date), value: Number(p.count || 0) })))

const followupSum = computed(() => followupPoints.value.reduce((s, p) => s + p.value, 0))
const patientSum = computed(() => patientPoints.value.reduce((s, p) => s + p.value, 0))

const diseaseItems = computed(() => disease.value.map((d) => ({ name: d.name || '未分类', value: Number(d.value || 0) })))
// 后端 followup-type 直接返回中文名（电话/现场/微信），不要再过一遍字典
const typeItems = computed(() => followupType.value.map((d) => ({ name: d.name || '未分类', value: Number(d.value || 0) })))
const rankItems = computed(() =>
  rank.value.map((r) => ({
    name: r.consultantName || '未命名',
    value: Number(r.monthFollowups || 0),
    sub: `负责 ${r.patientCount ?? 0} 人 · 累计 ${r.totalFollowups ?? 0} 次`,
  }))
)
const hospitalItems = computed(() =>
  hospitals.value.map((h) => ({ name: h.hospitalName || '未命名', value: Number(h.patientCount || 0) }))
)

const hospitalTable = computed(() => hospitals.value.slice(0, 8))

async function loadAll() {
  loading.value = true
  const results = await Promise.allSettled([
    dashboardApi.overview(),
    dashboardApi.diseaseDistribution(),
    dashboardApi.followupType(),
    dashboardApi.followupTrend(days.value),
    dashboardApi.patientTrend(days.value),
    dashboardApi.consultantRank(),
    dashboardApi.hospitalComparison(),
  ])
  const [o, d, ft, tr, pt, rk, hp] = results
  if (o.status === 'fulfilled') overview.value = o.value
  if (d.status === 'fulfilled') disease.value = d.value || []
  if (ft.status === 'fulfilled') followupType.value = ft.value || []
  if (tr.status === 'fulfilled') trend.value = tr.value || []
  if (pt.status === 'fulfilled') patientTrend.value = pt.value || []
  if (rk.status === 'fulfilled') rank.value = rk.value || []
  if (hp.status === 'fulfilled') hospitals.value = hp.value || []
  const failed = results.filter((r) => r.status === 'rejected').length
  if (failed) toast.error(`${failed} 个统计接口加载失败`)
  loading.value = false
}

async function changeDays(d) {
  if (days.value === d) return
  days.value = d
  const [tr, pt] = await Promise.allSettled([dashboardApi.followupTrend(d), dashboardApi.patientTrend(d)])
  if (tr.status === 'fulfilled') trend.value = tr.value || []
  if (pt.status === 'fulfilled') patientTrend.value = pt.value || []
}

onMounted(loadAll)
</script>

<template>
  <div class="page">
    <div v-if="isRegionManager" class="scope-bar">
      <AppIcon name="shield" :size="14" />
      <span>
        当前视角：<strong>{{ regionLabel(session.user?.regionCode) }}</strong>
        <em>{{ session.user?.regionCode }}</em>
      </span>
      <span class="scope-note">仅统计该管辖范围内的医院与患者，未归属医院的患者不计入</span>
    </div>

    <div class="stat-grid">
      <RouterLink v-for="c in cards" :key="c.key" :to="c.to || '/dashboard'" class="stat stat-link" :class="c.tone">
        <div class="stat-top">
          <AppIcon :name="c.icon" :size="14" />
          {{ c.label }}
          <AppIcon v-if="c.to" name="chevronRight" :size="12" class="stat-arrow" />
        </div>
        <div class="stat-value">
          <template v-if="loading && c.value == null"><span class="skeleton" style="height: 22px; width: 58px" /></template>
          <template v-else>{{ c.value ?? '—' }}<small>{{ c.unit }}</small></template>
        </div>
        <div class="stat-hint">{{ c.hint }}</div>
      </RouterLink>
    </div>

    <div class="chart-row">
      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">随访趋势</h3>
            <p class="panel-sub">近 {{ days }} 天共 {{ followupSum }} 次随访</p>
          </div>
          <div class="seg">
            <button v-for="d in [7, 14, 30]" :key="d" class="seg-item" :class="{ 'is-active': days === d }" @click="changeDays(d)">
              {{ d }} 天
            </button>
          </div>
        </div>
        <div class="panel-body">
          <LineChart :points="followupPoints" :height="200" unit="次" />
        </div>
      </section>

      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">新增患者</h3>
            <p class="panel-sub">近 {{ days }} 天新增 {{ patientSum }} 人</p>
          </div>
        </div>
        <div class="panel-body">
          <LineChart :points="patientPoints" :height="200" color="#2c62b8" unit="人" />
        </div>
      </section>
    </div>

    <div class="chart-row">
      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">病种分布</h3>
            <p class="panel-sub">TOP 10 · 按患者数</p>
          </div>
        </div>
        <div class="panel-body">
          <DonutChart :items="diseaseItems" center-label="患者" unit="人" />
        </div>
      </section>

      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">随访方式</h3>
            <p class="panel-sub">微信 / 电话 / 现场</p>
          </div>
        </div>
        <div class="panel-body">
          <BarList :items="typeItems" unit="次" />
        </div>
      </section>

      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">{{ isRegionManager ? '本区域顾问效能' : '顾问排名' }}</h3>
            <p class="panel-sub">本月随访次数</p>
          </div>
        </div>
        <div class="panel-body">
          <BarList :items="rankItems" unit="次" color="#2c62b8" />
        </div>
      </section>
    </div>

    <div class="chart-row">
      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">{{ isRegionManager ? '本区域医院对比' : '医院对比' }}</h3>
            <p class="panel-sub">按患者规模排序</p>
          </div>
        </div>
        <div class="panel-body">
          <BarList :items="hospitalItems" unit="人" />
        </div>
      </section>

      <section class="panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">机构明细</h3>
            <p class="panel-sub">患者 / 随访 / 预警</p>
          </div>
        </div>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th style="min-width: 148px">医院</th>
                <th style="width: 78px">患者</th>
                <th style="width: 78px">随访</th>
                <th style="width: 82px">预警</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="h in hospitalTable" :key="h.hospitalId">
                <td style="font-size: 12.5px">{{ h.hospitalName }}</td>
                <td class="num">{{ h.patientCount ?? 0 }}</td>
                <td class="num">{{ h.followupCount ?? 0 }}</td>
                <td class="num">
                  <span v-if="Number(h.warningCount) > 0" class="badge badge-red">{{ h.warningCount }}</span>
                  <span v-else class="muted-num">0</span>
                </td>
              </tr>
              <tr v-if="!hospitalTable.length && !loading">
                <td colspan="4" style="text-align: center; color: var(--muted-2); padding: 24px">暂无数据</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.scope-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
  padding: 10px 13px;
  border-radius: 12px;
  border: 1px solid var(--line-soft);
  background: var(--surface-2);
  font-size: 12.5px;
  color: var(--muted);
}
.scope-bar strong {
  color: var(--ink-2);
  font-weight: 600;
}
.scope-bar em {
  margin-left: 6px;
  font-style: normal;
  font-variant-numeric: tabular-nums;
  opacity: 0.7;
}
.scope-bar .scope-note {
  margin-left: auto;
  font-size: 12px;
  opacity: 0.8;
}
@media (max-width: 720px) {
  .scope-bar .scope-note {
    margin-left: 0;
  }
}

.stat-link {
  text-decoration: none;
  transition: border-color 0.15s ease, box-shadow 0.15s ease, transform 0.15s ease;
}
.stat-link:hover {
  border-color: var(--primary-line, rgba(15, 118, 110, 0.28));
  box-shadow: var(--shadow-sm, 0 4px 14px rgba(20, 40, 36, 0.07));
  transform: translateY(-1px);
}
.stat-arrow {
  margin-left: auto;
  color: var(--muted-2);
}
.chart-row {
  display: grid;
  gap: 12px;
}
.chart-row:has(> :nth-child(3)) {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
.chart-row:has(> :nth-child(2)) {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.chart-row:has(> :nth-child(3)) .panel {
  min-width: 0;
}
.muted-num {
  color: var(--muted-2);
  font-size: 12px;
}
@media (max-width: 1080px) {
  .chart-row,
  .chart-row:has(> :nth-child(3)),
  .chart-row:has(> :nth-child(2)) {
    grid-template-columns: 1fr;
  }
}
</style>
