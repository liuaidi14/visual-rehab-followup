<script setup>
import { computed, ref, watch } from 'vue'
import AppDrawer from './AppDrawer.vue'
import AppIcon from './AppIcon.vue'
import FollowupDialog from './FollowupDialog.vue'
import MedicalRecordDialog from './MedicalRecordDialog.vue'
import RemarkDialog from './RemarkDialog.vue'
import ScaleDialog from './ScaleDialog.vue'
import LineChart from './charts/LineChart.vue'
import { followupApi, medicalApi, patientApi, scaleApi } from '../lib/api'
import { canEditBusiness, isRegionManager } from '../stores/session'
import { toast } from '../stores/toast'
import {
  belongName,
  followupStatusTone,
  followupTypeName,
  fmtDate,
  fmtDateTime,
  initials,
  monthDay,
  scaleTypeName,
} from '../lib/format'

const props = defineProps({
  open: { type: Boolean, default: false },
  patientId: { type: [Number, String], default: null },
})
const emit = defineEmits(['close', 'edit', 'changed'])

const TABS = [
  { key: 'profile', label: '档案' },
  { key: 'followups', label: '随访记录' },
  { key: 'medical', label: '病历' },
  { key: 'scales', label: '量表' },
]

const tab = ref('profile')
const loading = ref(false)
const error = ref('')
const patient = ref(null)
const followups = ref([])
const medical = ref([])
const scales = ref([])
const trendScaleId = ref('')
const trend = ref([])

const followupOpen = ref(false)
const scaleOpen = ref(false)
const medicalOpen = ref(false)
const editingMedical = ref(null)
const closeOpen = ref(false)
const closing = ref(false)
const reopenOpen = ref(false)

const STATUS_TEXT = { 1: '待随访', 2: '随访中', 3: '已随访', 4: '流失预警', 5: '已流失' }

const activeScale = computed(() => scales.value.find((s) => String(s.scaleId) === String(trendScaleId.value)))

async function load(id) {
  loading.value = true
  error.value = ''
  patient.value = null
  followups.value = []
  medical.value = []
  scales.value = []
  trend.value = []
  trendScaleId.value = ''
  tab.value = 'profile'
  try {
    patient.value = await patientApi.detail(id)
    const [fu, mr, sc] = await Promise.allSettled([
      followupApi.page({ patientId: id, pageNum: 1, pageSize: 20 }),
      medicalApi.page({ patientId: id, pageNum: 1, pageSize: 20 }),
      scaleApi.records({ patientId: id, pageNum: 1, pageSize: 20 }),
    ])
    if (fu.status === 'fulfilled') followups.value = fu.value?.list || []
    if (mr.status === 'fulfilled') medical.value = mr.value?.list || []
    if (sc.status === 'fulfilled') scales.value = sc.value?.list || []
    if (scales.value.length) {
      trendScaleId.value = scales.value[0].scaleId
      loadTrend()
    }
  } catch (e) {
    error.value = e.message || '加载患者档案失败'
  } finally {
    loading.value = false
  }
}

async function loadTrend() {
  if (!patient.value?.id || !trendScaleId.value) return
  try {
    const points = (await scaleApi.trend(patient.value.id, trendScaleId.value)) || []
    trend.value = points.map((p) => ({ label: monthDay(p.date), value: Number(p.score) || 0, level: p.level }))
  } catch {
    trend.value = []
  }
}

watch(
  () => [props.open, props.patientId],
  ([open, id]) => {
    if (open && id) load(id)
  }
)

watch(trendScaleId, () => loadTrend())

async function revealPhone() {
  if (!patient.value) return
  try {
    const data = await patientApi.phone(patient.value.id)
    const phone = typeof data === 'string' ? data : data?.phone
    if (phone) {
      patient.value.phone = phone
      toast.success('已记录本次查看')
    }
  } catch (e) {
    toast.error(e.message || '查看失败')
  }
}

async function onFollowupSaved() {
  toast.success('随访已登记')
  emit('changed')
  await load(props.patientId)
}

async function onScaleSaved() {
  emit('changed')
  await load(props.patientId)
}

async function onMedicalSaved() {
  emit('changed')
  await load(props.patientId)
}

function openMedical(record) {
  editingMedical.value = record || null
  medicalOpen.value = true
}

async function submitClose(reason) {
  closing.value = true
  try {
    await patientApi.close(patient.value.id, reason)
    toast.success('已结案，随访计划同步终止')
    closeOpen.value = false
    emit('changed')
    await load(props.patientId)
  } catch (e) {
    toast.error(e.message || '结案失败')
  } finally {
    closing.value = false
  }
}

async function submitReopen() {
  closing.value = true
  try {
    await patientApi.reopen(patient.value.id)
    toast.success('已恢复在管')
    reopenOpen.value = false
    emit('changed')
    await load(props.patientId)
  } catch (e) {
    toast.error(e.message || '操作失败')
  } finally {
    closing.value = false
  }
}

const isClosed = computed(() => Number(patient.value?.status) === 3)

/** 区域经理只读业务数据，完整手机号仍归顾问/医生/管理员，后端也拦着 */
const canRevealPhone = computed(() => !isRegionManager.value)

const today = computed(() => {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
})

const overdue = computed(
  () => patient.value?.nextFollowupDate && patient.value.nextFollowupDate < today.value
)
</script>

<template>
  <AppDrawer
    :open="open"
    :title="loading ? '患者档案' : patient?.realName || '患者档案'"
    :subtitle="patient ? [patient.medicalRecordNo || `ID ${patient.id}`, patient.primaryDisease].filter(Boolean).join(' · ') : ''"
    width="680px"
    @close="emit('close')"
  >
    <template #actions>
      <button v-if="patient && !isClosed && canEditBusiness" class="btn btn-ghost btn-sm" @click="closeOpen = true">
        <AppIcon name="check" :size="13" />
        结案
      </button>
      <button v-if="patient && isClosed && canEditBusiness" class="btn btn-ghost btn-sm" @click="reopenOpen = true">
        <AppIcon name="refresh" :size="13" />
        撤销结案
      </button>
      <button v-if="patient && canEditBusiness" class="btn btn-ghost btn-sm" @click="emit('edit', patient)">
        <AppIcon name="fileText" :size="13" />
        编辑
      </button>
    </template>

    <div v-if="error" class="form-error">{{ error }}</div>
    <div v-else-if="loading" class="loading-line">
      <AppIcon name="refresh" :size="14" class="spin" />
      正在加载档案…
    </div>

    <template v-else-if="patient">
      <div v-if="isClosed" class="closed-banner">
        <strong>已结案</strong>
        <span>{{ patient.closeReason || '未填写原因' }}</span>
        <span class="closed-time">{{ fmtDateTime(patient.closedAt) }}</span>
      </div>

      <div class="hero">
        <span class="hero-avatar">{{ initials(patient.realName) }}</span>
        <div class="hero-main">
          <div class="hero-name">
            {{ patient.realName }}
            <span class="badge" :class="followupStatusTone(patient.followupStatus)">
              {{ STATUS_TEXT[patient.followupStatus] || '待随访' }}
            </span>
            <span v-if="overdue" class="badge badge-red">随访逾期</span>
          </div>
          <div class="hero-meta">
            <span>{{ patient.primaryDisease || '未填写诊断' }}</span>
            <span v-if="patient.age">· {{ patient.age }} 岁</span>
            <span v-if="patient.currentConsultantName">· 顾问 {{ patient.currentConsultantName }}</span>
          </div>
        </div>
        <div class="hero-actions">
          <button v-if="canEditBusiness" class="btn btn-ghost btn-sm" @click="followupOpen = true">
            <AppIcon name="phone" :size="13" />
            登记随访
          </button>
          <button v-if="canEditBusiness" class="btn btn-ghost btn-sm" @click="scaleOpen = true">
            <AppIcon name="activity" :size="13" />
            量表评测
          </button>
        </div>
      </div>

      <div class="tabs" style="margin: 0 -20px 16px; padding: 0 14px">
        <button
          v-for="t in TABS"
          :key="t.key"
          class="tab"
          :class="{ 'is-active': tab === t.key }"
          @click="tab = t.key"
        >
          {{ t.label }}
          <span v-if="t.key === 'followups' && followups.length" class="tab-count">{{ followups.length }}</span>
          <span v-if="t.key === 'medical' && medical.length" class="tab-count">{{ medical.length }}</span>
          <span v-if="t.key === 'scales' && scales.length" class="tab-count">{{ scales.length }}</span>
        </button>
      </div>

      <!-- 档案 -->
      <div v-if="tab === 'profile'" class="kv">
        <div class="kv-item">
          <span class="kv-label">联系电话</span>
          <span class="kv-value">
            {{ patient.phone || '—' }}
            <button v-if="canRevealPhone && patient.phone && patient.phone.includes('*')" class="link-btn" @click="revealPhone">
              查看完整
            </button>
          </span>
        </div>
        <div class="kv-item">
          <span class="kv-label">出生日期</span>
          <span class="kv-value">{{ fmtDate(patient.birthDate) }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">身份证号</span>
          <span class="kv-value">{{ patient.idCardNo || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">患者来源</span>
          <span class="kv-value">{{ patient.source || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">主诊断</span>
          <span class="kv-value">{{ patient.primaryDisease || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">次要诊断</span>
          <span class="kv-value">{{ patient.secondaryDisease || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">归属</span>
          <span class="kv-value">{{ belongName(patient.belongStatus) }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">训练依从性</span>
          <span class="kv-value">{{ patient.followupCompliance ? `${patient.followupCompliance} / 5` : '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">责任顾问</span>
          <span class="kv-value">{{ patient.currentConsultantName || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">责任医生</span>
          <span class="kv-value">{{ patient.currentDoctorName || '—' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">下次随访</span>
          <span class="kv-value" :class="{ 'is-overdue': overdue }">{{ fmtDate(patient.nextFollowupDate) }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">建档时间</span>
          <span class="kv-value">{{ fmtDateTime(patient.createTime) }}</span>
        </div>
        <div class="kv-item kv-full">
          <span class="kv-label">备注</span>
          <span class="kv-value">{{ patient.remark || '—' }}</span>
        </div>
      </div>

      <!-- 随访记录 -->
      <div v-else-if="tab === 'followups'">
        <div v-if="!followups.length" class="empty">
          <div class="empty-mark"><AppIcon name="phone" :size="20" /></div>
          <div class="empty-title">还没有随访记录</div>
          <div class="empty-desc">登记一次随访后，会自动更新患者状态与下次随访计划</div>
        </div>
        <ol v-else class="timeline">
          <li v-for="item in followups" :key="item.id" class="tl-item">
            <span class="tl-dot" :class="{ 'is-abnormal': item.isAbnormal }" />
            <div class="tl-body">
              <div class="tl-head">
                <span class="tl-title">{{ item.followupType === 4 ? '患者打卡' : followupTypeName(item.followupType) + '随访' }}</span>
                <span class="badge badge-outline">{{ fmtDateTime(item.followupDate) }}</span>
                <span v-if="item.isAbnormal" class="badge badge-red">异常</span>
                <span v-else class="badge badge-teal">正常</span>
              </div>
              <p class="tl-text">{{ item.contentSummary || '未填写内容摘要' }}</p>
              <div class="tl-meta">
                <span>顾问 {{ item.consultantName || '—' }}</span>
                <span v-if="item.complianceScore">依从性 {{ item.complianceScore }}/5</span>
                <span v-if="item.completionRate != null">训练完成度 {{ item.completionRate }}%</span>
                <span v-if="item.nextFollowupDate">下次 {{ fmtDate(item.nextFollowupDate) }}</span>
              </div>
            </div>
          </li>
        </ol>
      </div>

      <!-- 病历 -->
      <div v-else-if="tab === 'medical'">
        <div class="mr-toolbar">
          <span class="hint">共 {{ medical.length }} 份 · 支持拍照上传与结构化指标</span>
          <button v-if="canEditBusiness" class="btn btn-primary btn-sm" @click="openMedical(null)">
            <AppIcon name="plus" :size="14" />
            上传病历
          </button>
        </div>
        <div v-if="!medical.length" class="empty">
          <div class="empty-mark"><AppIcon name="fileText" :size="20" /></div>
          <div class="empty-title">暂无病历</div>
          <div class="empty-desc">拍下验光单或诊断证明上传，随访时可直接对照历史数据</div>
        </div>
        <div v-else class="mr-list">
          <article v-for="item in medical" :key="item.id" class="mr-card">
            <header class="mr-head">
              <span class="mr-date">{{ fmtDateTime(item.visitDate) }}</span>
              <span v-if="item.recordType" class="badge badge-outline">{{ item.recordType }}</span>
              <span class="badge badge-teal">{{ item.diagnosis || '未填写诊断' }}</span>
              <span class="mr-doctor">{{ item.doctorName || '—' }}</span>
              <button class="link-btn" style="margin-left: auto" @click="openMedical(item)">编辑</button>
            </header>
            <div v-if="item.visualAcuityLeft != null || item.visualAcuityRight != null" class="mr-field">
              <span class="kv-label">视力</span>
              <p>左 {{ item.visualAcuityLeft ?? '—' }} / 右 {{ item.visualAcuityRight ?? '—' }}{{ item.intraocularPressure ? ` · 眼压 ${item.intraocularPressure}` : '' }}</p>
            </div>
            <div class="mr-field">
              <span class="kv-label">处方</span>
              <p>{{ item.prescription || '—' }}</p>
            </div>
            <div class="mr-field">
              <span class="kv-label">医嘱</span>
              <p>{{ item.notes || '—' }}</p>
            </div>
            <div v-if="item.imageUrls?.length" class="mr-images">
              <a
                v-for="(url, i) in item.imageUrls"
                :key="url"
                class="mr-image"
                :href="url"
                target="_blank"
                rel="noreferrer"
              >
                <AppIcon name="external" :size="12" />
                附件 {{ i + 1 }}
              </a>
            </div>
          </article>
        </div>
      </div>

      <!-- 量表 -->
      <div v-else-if="tab === 'scales'">
        <div v-if="!scales.length" class="empty">
          <div class="empty-mark"><AppIcon name="activity" :size="20" /></div>
          <div class="empty-title">还没有评测记录</div>
          <div class="empty-desc">用 GAD-7 等量表做一次基线评估，后续可对比分数变化</div>
        </div>
        <template v-else>
          <div class="trend-head">
            <select v-model="trendScaleId" class="control">
              <option v-for="s in scales" :key="s.scaleId" :value="s.scaleId">{{ s.scaleName }}</option>
            </select>
            <span class="hint">
              {{ activeScale ? `${scaleTypeName(activeScale.scaleType)}量表 · 共 ${trend.length} 次` : '' }}
            </span>
          </div>
          <div class="trend-chart">
            <LineChart :points="trend" :height="170" color="#2c62b8" unit="分" />
          </div>
        </template>
        <div class="scale-list">
          <div v-for="item in scales" :key="item.id" class="scale-row">
            <div class="scale-main">
              <span class="scale-name">{{ item.scaleName }}</span>
              <span class="cell-sub">{{ fmtDateTime(item.assessDate) }} · {{ item.consultantName || '—' }}</span>
            </div>
            <span class="scale-score">{{ item.totalScore }}</span>
            <span class="badge badge-outline">{{ item.resultLevel || '—' }}</span>
          </div>
        </div>
      </div>
    </template>

    <FollowupDialog :open="followupOpen" :patient="patient" @close="followupOpen = false" @saved="onFollowupSaved" />
    <ScaleDialog :open="scaleOpen" :patient="patient" @close="scaleOpen = false" @saved="onScaleSaved" />
    <MedicalRecordDialog
      :open="medicalOpen"
      :patient="patient"
      :record="editingMedical"
      @close="medicalOpen = false"
      @saved="onMedicalSaved"
    />
    <RemarkDialog
      :open="closeOpen"
      title="患者结案"
      desc="结案后该患者不再产生随访计划与逾期提醒，数据仍保留可查"
      label="结案原因"
      placeholder="如：矫正视力达标，训练结束 / 转上级医院 / 家属要求中止"
      confirm-text="确认结案"
      required
      :loading="closing"
      @close="closeOpen = false"
      @confirm="submitClose"
    />
    <RemarkDialog
      :open="reopenOpen"
      title="撤销结案"
      desc="恢复为在管状态后，需要重新安排随访计划"
      label="说明"
      placeholder="简单说明为什么撤销结案（选填）"
      confirm-text="恢复在管"
      :loading="closing"
      @close="reopenOpen = false"
      @confirm="submitReopen"
    />
  </AppDrawer>
</template>

<style scoped>
.closed-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  padding: 8px 11px;
  border-radius: 10px;
  background: rgba(120, 128, 140, 0.1);
  border: 1px solid var(--line-soft);
  font-size: 12px;
  color: var(--muted);
}
.closed-banner strong {
  color: var(--ink-2);
  font-weight: 600;
}
.closed-banner .closed-time {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
}
.mr-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}
.hero {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: var(--radius);
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  margin-bottom: 14px;
}
.hero-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 13px;
  flex: none;
  background: var(--primary-soft);
  color: var(--primary-ink);
  font-size: 15px;
  font-weight: 600;
}
.hero-main {
  flex: 1;
  min-width: 0;
}
.hero-name {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 15px;
  font-weight: 600;
}
.hero-meta {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  margin-top: 2px;
  font-size: 12px;
  color: var(--muted);
}
.hero-actions {
  display: flex;
  gap: 6px;
  flex: none;
}

.link-btn {
  margin-left: 4px;
  font-size: 11.5px;
  color: var(--primary);
  text-decoration: underline;
  text-underline-offset: 2px;
}
.is-overdue {
  color: var(--crisis);
  font-weight: 500;
}

/* 时间线 */
.timeline {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}
.tl-item {
  position: relative;
  display: flex;
  gap: 12px;
  padding: 0 0 16px 0;
}
.tl-item::before {
  content: '';
  position: absolute;
  left: 4px;
  top: 14px;
  bottom: 0;
  width: 1px;
  background: var(--line);
}
.tl-item:last-child::before {
  display: none;
}
.tl-dot {
  width: 9px;
  height: 9px;
  border-radius: 99px;
  margin-top: 6px;
  flex: none;
  background: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-soft);
  z-index: 1;
}
.tl-dot.is-abnormal {
  background: var(--crisis);
  box-shadow: 0 0 0 3px var(--crisis-soft);
}
.tl-body {
  flex: 1;
  min-width: 0;
}
.tl-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.tl-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.tl-text {
  margin: 5px 0 0;
  font-size: 12.5px;
  color: var(--ink-2);
  line-height: 1.65;
}
.tl-meta {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 5px;
  font-size: 11.5px;
  color: var(--muted-2);
}

/* 病历 */
.mr-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.mr-card {
  padding: 13px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface);
}
.mr-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.mr-date {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink);
}
.mr-doctor {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--muted-2);
}
.mr-field {
  margin-top: 7px;
}
.mr-field p {
  font-size: 12.5px;
  color: var(--ink-2);
  line-height: 1.65;
  white-space: pre-wrap;
}
.mr-images {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 9px;
}
.mr-image {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 8px;
  border-radius: 7px;
  background: var(--surface-3);
  font-size: 11.5px;
  color: var(--muted);
}
.mr-image:hover {
  color: var(--primary-ink);
}

/* 量表 */
.trend-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}
.trend-chart {
  padding: 6px 0 10px;
  border-bottom: 1px solid var(--line-soft);
  margin-bottom: 10px;
}
.scale-list {
  display: flex;
  flex-direction: column;
}
.scale-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 2px;
  border-bottom: 1px solid var(--line-soft);
}
.scale-row:last-child {
  border-bottom: 0;
}
.scale-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.scale-name {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink);
}
.scale-score {
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 600;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
</style>
