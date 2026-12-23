<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import Pager from '../components/Pager.vue'
import PatientDrawer from '../components/PatientDrawer.vue'
import PatientFormDialog from '../components/PatientFormDialog.vue'
import { hospitalApi, patientApi } from '../lib/api'
import { usePagedQuery } from '../composables/usePagedQuery'
import { canEditBusiness, session } from '../stores/session'
import { toast } from '../stores/toast'
import { fmtDate, followupStatusTone, initials } from '../lib/format'

const isAdmin = computed(() => Number(session.user?.role) === 4)

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize, reset } =
  usePagedQuery(patientApi.page, { keyword: '', followupStatus: '', source: '', hospitalId: '' }, { pageSize: 10 })

const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 1, label: '待随访' },
  { value: 2, label: '随访中' },
  { value: 3, label: '已随访' },
  { value: 4, label: '流失预警' },
  { value: 5, label: '已流失' },
]
const SOURCE_OPTIONS = ['门诊', '住院', '社区转介', '线上咨询', '家属陪同']

const STATUS_TEXT = { 1: '待随访', 2: '随访中', 3: '已随访', 4: '流失预警', 5: '已流失' }

const hospitals = ref([])
const drawerId = ref(null)
const drawerOpen = ref(false)
const formOpen = ref(false)
const editing = ref(null)
const revealId = ref(null)

let searchTimer = null

const today = new Date().toISOString().slice(0, 10)
const isOverdue = (date) => Boolean(date) && date < today

function openDrawer(row) {
  drawerId.value = row.id
  drawerOpen.value = true
}

function openCreate() {
  editing.value = null
  formOpen.value = true
}

function openEdit(row) {
  editing.value = row
  formOpen.value = true
}

async function onSaved() {
  await load()
}

async function refresh() {
  await load()
  toast.success('已刷新')
}

async function revealPhone(row) {
  if (revealId.value === row.id) {
    revealId.value = null
    return
  }
  try {
    const data = await patientApi.phone(row.id)
    const phone = typeof data === 'string' ? data : data?.phone
    if (phone) {
      row.phone = phone
      revealId.value = row.id
      toast.success('已记录本次查看')
    }
  } catch (e) {
    toast.error(e.message || '查看失败')
  }
}

watch(
  () => filters.keyword,
  () => {
    clearTimeout(searchTimer)
    searchTimer = setTimeout(search, 320)
  }
)

watch(
  () => [filters.followupStatus, filters.source, filters.hospitalId],
  () => search()
)

onMounted(async () => {
  await load()
  if (isAdmin.value) {
    try {
      hospitals.value = (await hospitalApi.options()) || []
    } catch {
      /* 下拉失败不影响列表 */
    }
  }
})
</script>

<template>
  <div class="page">
    <section class="panel">
      <div class="toolbar">
        <label class="search-box">
          <AppIcon name="search" :size="15" />
          <input v-model="filters.keyword" class="input" placeholder="姓名 / 手机号 / 病历号" />
        </label>

        <select v-model="filters.followupStatus" class="control">
          <option v-for="o in STATUS_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
        </select>

        <select v-model="filters.source" class="control">
          <option value="">全部来源</option>
          <option v-for="s in SOURCE_OPTIONS" :key="s" :value="s">{{ s }}</option>
        </select>

        <select v-if="isAdmin && hospitals.length" v-model="filters.hospitalId" class="control">
          <option value="">全部医院</option>
          <option v-for="h in hospitals" :key="h.id" :value="h.id">{{ h.hospitalName }}</option>
        </select>

        <button v-if="filters.keyword || filters.followupStatus || filters.source || filters.hospitalId" class="btn btn-quiet btn-sm" @click="reset">
          清空筛选
        </button>

        <div class="grow" />

        <button class="icon-btn" title="刷新" :disabled="loading" @click="refresh">
          <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
        </button>
        <button v-if="canEditBusiness" class="btn btn-primary" @click="openCreate">
          <AppIcon name="plus" :size="15" />
          新建患者
        </button>
      </div>

      <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th style="min-width: 168px">患者</th>
              <th style="min-width: 150px">诊断</th>
              <th style="min-width: 130px">联系电话</th>
              <th style="min-width: 108px">责任顾问</th>
              <th style="min-width: 100px">随访状态</th>
              <th style="min-width: 104px">下次随访</th>
              <th style="width: 132px" />
            </tr>
          </thead>
          <tbody>
            <template v-if="loading">
              <tr v-for="n in 6" :key="`sk-${n}`">
                <td colspan="7"><div class="skeleton" style="height: 18px" /></td>
              </tr>
            </template>
            <template v-else>
              <tr v-for="row in list" :key="row.id" class="is-clickable" @click="openDrawer(row)">
              <td>
                <div class="person">
                  <span class="person-avatar">{{ initials(row.realName) }}</span>
                  <div class="cell-main">
                    <span class="cell-title">{{ row.realName }}</span>
                    <span class="cell-sub">{{ row.medicalRecordNo || `ID ${row.id}` }} · {{ row.source || '未标记来源' }}</span>
                  </div>
                </div>
              </td>
              <td>
                <div class="cell-main">
                  <span class="cell-title" style="font-weight: 400">{{ row.primaryDisease || '—' }}</span>
                  <span v-if="row.secondaryDisease" class="cell-sub">{{ row.secondaryDisease }}</span>
                </div>
              </td>
              <td class="nowrap" @click.stop>
                <button class="phone-cell" :title="revealId === row.id ? '已显示' : '查看完整号码'" @click="revealPhone(row)">
                  <span>{{ row.phone || '—' }}</span>
                  <AppIcon v-if="row.phone?.includes('*')" name="search" :size="12" />
                </button>
              </td>
              <td>
                <div class="cell-main">
                  <span style="font-size: 12.5px">{{ row.currentConsultantName || '—' }}</span>
                  <span v-if="row.currentDoctorName" class="cell-sub">{{ row.currentDoctorName }}</span>
                </div>
              </td>
              <td>
                <div class="cell-main">
                  <span v-if="Number(row.status) === 3" class="badge badge-outline">已结案</span>
                  <span v-else class="badge" :class="followupStatusTone(row.followupStatus)">
                    {{ STATUS_TEXT[row.followupStatus] || '待随访' }}
                  </span>
                  <span v-if="Number(row.status) === 3" class="cell-sub">{{ row.closeReason || '未填写原因' }}</span>
                  <span v-else-if="row.followupCompliance" class="cell-sub">依从性 {{ row.followupCompliance }}/5</span>
                </div>
              </td>
              <td class="nowrap">
                <span :class="{ 'overdue-text': isOverdue(row.nextFollowupDate) }">
                  {{ fmtDate(row.nextFollowupDate) }}
                </span>
                <span v-if="isOverdue(row.nextFollowupDate)" class="badge badge-red" style="margin-left: 5px">逾期</span>
              </td>
              <td @click.stop>
                <div class="table-actions">
                  <button class="btn btn-quiet btn-sm" @click="openDrawer(row)">档案</button>
                  <button v-if="canEditBusiness" class="btn btn-quiet btn-sm" @click="openEdit(row)">编辑</button>
                </div>
              </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div v-if="isEmpty" class="empty">
        <div class="empty-mark"><AppIcon name="users" :size="20" /></div>
        <div class="empty-title">没有符合条件的患者</div>
        <div class="empty-desc">换个关键词，或清空筛选条件再看看</div>
      </div>

      <Pager
        v-if="!isEmpty"
        :page-num="pageNum"
        :pages="pages"
        :total="total"
        :page-size="pageSize"
        @change="goTo"
        @size="changeSize"
      />
    </section>

    <PatientDrawer
      :open="drawerOpen"
      :patient-id="drawerId"
      @close="drawerOpen = false"
      @changed="load"
      @edit="(p) => { drawerOpen = false; openEdit(p) }"
    />

    <PatientFormDialog :open="formOpen" :patient="editing" @close="formOpen = false" @saved="onSaved" />
  </div>
</template>

<style scoped>
.phone-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: var(--ink-2);
  font-variant-numeric: tabular-nums;
}
.phone-cell:hover {
  color: var(--primary);
}
.overdue-text {
  color: var(--crisis);
  font-weight: 500;
}
</style>
