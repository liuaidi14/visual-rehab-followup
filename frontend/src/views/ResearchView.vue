<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import AppModal from '../components/AppModal.vue'
import Pager from '../components/Pager.vue'
import GenericRemarkDialog from '../components/RemarkDialog.vue'
import { researchApi } from '../lib/api'
import { usePagedQuery } from '../composables/usePagedQuery'
import { session } from '../stores/session'
import { toast } from '../stores/toast'
import { fmtDate, fmtDateTime } from '../lib/format'

/**
 * 科研数据导出（需审批）
 * 医生/顾问：提交申请、查看我的申请、审批通过后下载匿名 CSV
 * 管理员：看全部申请并审批
 */
const isAdmin = computed(() => Number(session.user?.role) === 4)

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize } =
  usePagedQuery(researchApi.page, { status: '' }, { pageSize: 10 })

const applyOpen = ref(false)
const busy = ref(false)
const formError = ref('')
const form = reactive({ purpose: '', disease: '', startDate: '', endDate: '' })

const approveOpen = ref(false)
const approving = ref(null)
const approvePass = ref(true)
const actionLoading = ref(false)

const DISEASES = ['弱视', '斜视', '近视', '远视', '散光', '白内障术后', '低视力', '眼球震颤', '其他']

const STATUS_TONE = { 1: 'badge-amber', 2: 'badge-teal', 3: 'badge-red' }

watch(
  () => filters.status,
  () => search()
)

function openApply() {
  form.purpose = ''
  form.disease = ''
  form.startDate = ''
  form.endDate = ''
  formError.value = ''
  applyOpen.value = true
}

async function submitApply() {
  if (!form.purpose.trim()) {
    formError.value = '请填写研究用途，管理员审批时需要依据'
    return
  }
  busy.value = true
  formError.value = ''
  try {
    await researchApi.apply({
      purpose: form.purpose.trim(),
      disease: form.disease || null,
      startDate: form.startDate || null,
      endDate: form.endDate || null,
    })
    toast.success('申请已提交，等待管理员审批')
    applyOpen.value = false
    await load()
  } catch (e) {
    formError.value = e.message || '提交失败'
  } finally {
    busy.value = false
  }
}

function openApprove(row, pass) {
  approving.value = row
  approvePass.value = pass
  approveOpen.value = true
}

async function submitApprove(remark) {
  if (!approving.value) return
  actionLoading.value = true
  try {
    await researchApi.approve(approving.value.id, approvePass.value, remark)
    toast.success(approvePass.value ? '已通过，申请人可下载' : '已驳回')
    approveOpen.value = false
    await load()
  } catch (e) {
    toast.error(e.message || '审批失败')
  } finally {
    actionLoading.value = false
  }
}

async function download(row) {
  try {
    await researchApi.download(row.id)
    toast.success('已开始下载，本次下载已记入操作日志')
  } catch (e) {
    toast.error(e.message || '下载失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <section class="panel">
      <div class="toolbar">
        <select v-model="filters.status" class="control">
          <option value="">全部状态</option>
          <option :value="1">待审批</option>
          <option :value="2">已通过</option>
          <option :value="3">已驳回</option>
        </select>

        <span class="hint" style="margin-left: 2px">
          导出内容不含姓名与手机号，审批通过后才能下载，每次下载都会留痕
        </span>

        <div class="grow" />

        <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
          <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
        </button>
        <button class="btn btn-primary" @click="openApply">
          <AppIcon name="plus" :size="15" />
          申请导出
        </button>
      </div>

      <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th style="min-width: 190px">研究用途</th>
              <th style="min-width: 150px">筛选条件</th>
              <th style="min-width: 110px">申请人</th>
              <th style="min-width: 96px">状态</th>
              <th style="min-width: 150px">审批意见</th>
              <th style="min-width: 140px">申请时间</th>
              <th style="width: 170px" />
            </tr>
          </thead>
          <tbody>
            <template v-if="loading">
              <tr v-for="n in 5" :key="`sk-${n}`">
                <td colspan="7"><div class="skeleton" style="height: 18px" /></td>
              </tr>
            </template>
            <template v-else>
              <tr v-for="row in list" :key="row.id">
                <td><span class="summary-cell">{{ row.purpose || '—' }}</span></td>
                <td style="font-size: 12.5px">{{ row.conditionText || '—' }}</td>
                <td style="font-size: 12.5px">{{ row.doctorName || '—' }}</td>
                <td>
                  <span class="badge" :class="STATUS_TONE[row.extractStatus] || 'badge-outline'">
                    {{ row.extractStatusText }}
                  </span>
                </td>
                <td>
                  <div class="cell-main">
                    <span style="font-size: 12.5px">{{ row.approveRemark || '—' }}</span>
                    <span v-if="row.approverName" class="cell-sub">{{ row.approverName }}</span>
                  </div>
                </td>
                <td class="nowrap" style="font-size: 12.5px">{{ fmtDateTime(row.createTime) }}</td>
                <td>
                  <div class="table-actions">
                    <template v-if="isAdmin && row.extractStatus === 1">
                      <button class="btn btn-quiet btn-sm" @click="openApprove(row, true)">通过</button>
                      <button class="btn btn-quiet btn-sm" @click="openApprove(row, false)">驳回</button>
                    </template>
                    <button
                      v-if="row.downloadable"
                      class="btn btn-quiet btn-sm"
                      @click="download(row)"
                    >
                      <AppIcon name="arrowDown" :size="13" />
                      下载
                    </button>
                  </div>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div v-if="isEmpty" class="empty">
        <div class="empty-mark"><AppIcon name="shield" :size="20" /></div>
        <div class="empty-title">还没有导出申请</div>
        <div class="empty-desc">提交申请后，管理员审批通过即可下载匿名化数据集</div>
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

    <AppModal
      :open="applyOpen"
      title="申请科研数据导出"
      desc="数据已匿名化（患者编号替代姓名手机号），通过审批后可下载 CSV"
      width="520px"
      @close="applyOpen = false"
    >
      <div v-if="formError" class="form-error" style="margin-bottom: 12px">{{ formError }}</div>
      <div class="form-grid">
        <div class="field span-2">
          <label class="label">研究用途 <em class="req">*</em></label>
          <textarea
            v-model="form.purpose"
            class="textarea"
            placeholder="如：弱视儿童遮盖治疗依从性与视力提升相关性研究（2026 年院内课题）"
          />
        </div>
        <div class="field">
          <label class="label">病种</label>
          <select v-model="form.disease" class="input">
            <option value="">全部病种</option>
            <option v-for="d in DISEASES" :key="d" :value="d">{{ d }}</option>
          </select>
        </div>
        <div class="field">
          <label class="label">起始日期</label>
          <input v-model="form.startDate" class="input" type="date" />
        </div>
        <div class="field">
          <label class="label">截止日期</label>
          <input v-model="form.endDate" class="input" type="date" />
        </div>
      </div>
      <template #footer>
        <button class="btn btn-ghost" @click="applyOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitApply">
          {{ busy ? '提交中…' : '提交申请' }}
        </button>
      </template>
    </AppModal>

    <GenericRemarkDialog
      :open="approveOpen"
      :title="approvePass ? '通过导出申请' : '驳回导出申请'"
      :desc="approvePass ? '通过后申请人即可下载该批数据，下载行为会被记录' : '建议说明驳回原因，便于申请人调整条件后重新提交'"
      label="审批意见"
      :placeholder="approvePass ? '如：同意，仅用于院内课题分析' : '如：样本量过小，建议扩大时间范围'"
      :confirm-text="approvePass ? '确认通过' : '确认驳回'"
      :tone="approvePass ? 'primary' : 'danger'"
      :required="!approvePass"
      :loading="actionLoading"
      @close="approveOpen = false"
      @confirm="submitApprove"
    />
  </div>
</template>

<style scoped>
.req {
  color: var(--crisis);
  font-style: normal;
}
</style>
