<script setup>
import { onMounted, ref, watch } from 'vue'
import AppIcon from '../AppIcon.vue'
import Pager from '../Pager.vue'
import { operationLogApi } from '../../lib/api'
import { usePagedQuery } from '../../composables/usePagedQuery'
import { fmtDateTime } from '../../lib/format'

/**
 * 操作日志：需求里「操作全留痕（IP/设备/时间）」和「数据导出留痕」的落地页。
 * 这里只读，不提供删除，避免审计链被破坏。
 */
const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize, reset } =
  usePagedQuery(operationLogApi.page, { keyword: '', module: '', operationType: '', startDate: '', endDate: '' }, { pageSize: 20 })

const MODULES = [
  { value: 'patient', label: '患者档案' },
  { value: 'followup', label: '随访记录' },
  { value: 'research', label: '科研导出' },
  { value: 'user', label: '账号' },
]

/** 把后端的 operationType 翻译成人话，审计时一眼能看懂 */
const OP_TEXT = {
  view_full_phone: '查看完整手机号',
  patient_close: '患者结案',
  patient_reopen: '撤销结案',
  followup_create: '新增随访',
  followup_update: '修改随访',
  followup_delete: '删除随访',
  research_apply: '提交导出申请',
  research_approve: '通过导出申请',
  research_reject: '驳回导出申请',
  research_export: '下载数据集',
  change_owner: '调整归属',
  update_status: '启停账号',
  reset_password: '重置密码',
  user_resign: '离职转交',
  patient_create: '新建患者',
  patient_update: '编辑患者',
  patient_delete: '删除患者',
  followup_abnormal: '异常随访',
}

const OP_TONE = {
  view_full_phone: 'badge-amber',
  research_export: 'badge-red',
  research_apply: 'badge-blue',
  patient_close: 'badge-outline',
  patient_delete: 'badge-red',
  user_resign: 'badge-amber',
}

let timer = null
watch(
  () => filters.keyword,
  () => {
    clearTimeout(timer)
    timer = setTimeout(search, 320)
  }
)
watch(() => [filters.module, filters.operationType, filters.startDate, filters.endDate], () => search())

const opText = (row) => OP_TEXT[row.operationType] || row.operationType || '—'
const opTone = (row) => OP_TONE[row.operationType] || 'badge-outline'
/** 设备只留浏览器+系统，完整 UA 太长 */
function deviceOf(ua) {
  if (!ua) return '—'
  const os = /Windows/i.test(ua) ? 'Windows' : /Android/i.test(ua) ? 'Android' : /iPhone|iPad/i.test(ua) ? 'iOS' : /Mac OS/i.test(ua) ? 'macOS' : '其他'
  const br = /Edg\//i.test(ua) ? 'Edge' : /Chrome\//i.test(ua) ? 'Chrome' : /Firefox\//i.test(ua) ? 'Firefox' : /Safari\//i.test(ua) ? 'Safari' : '未知'
  return `${br} · ${os}`
}

onMounted(load)
</script>

<template>
  <div class="panel">
    <div class="toolbar">
      <label class="search-box">
        <AppIcon name="search" :size="15" />
        <input v-model="filters.keyword" class="input" placeholder="操作人姓名 / 工号" />
      </label>

      <select v-model="filters.module" class="control">
        <option value="">全部模块</option>
        <option v-for="m in MODULES" :key="m.value" :value="m.value">{{ m.label }}</option>
      </select>

      <select v-model="filters.operationType" class="control">
        <option value="">全部操作</option>
        <option v-for="(label, key) in OP_TEXT" :key="key" :value="key">{{ label }}</option>
      </select>

      <input v-model="filters.startDate" class="control" type="date" />
      <input v-model="filters.endDate" class="control" type="date" />

      <button
        v-if="filters.keyword || filters.module || filters.operationType || filters.startDate || filters.endDate"
        class="btn btn-quiet btn-sm"
        @click="reset"
      >
        清空
      </button>

      <div class="grow" />

      <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
      </button>
    </div>

    <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th style="min-width: 150px">时间</th>
            <th style="min-width: 130px">操作人</th>
            <th style="min-width: 150px">操作</th>
            <th style="min-width: 190px">说明</th>
            <th style="min-width: 120px">IP</th>
            <th style="min-width: 130px">设备</th>
          </tr>
        </thead>
        <tbody>
          <template v-if="loading">
            <tr v-for="n in 6" :key="`sk-${n}`">
              <td colspan="6"><div class="skeleton" style="height: 18px" /></td>
            </tr>
          </template>
          <template v-else>
            <tr v-for="row in list" :key="row.id">
              <td class="nowrap" style="font-size: 12.5px">{{ fmtDateTime(row.createTime) }}</td>
              <td>
                <div class="cell-main">
                  <span style="font-size: 12.5px">{{ row.userName || `用户 ${row.userId}` }}</span>
                  <span class="cell-sub">{{ row.roleName }}{{ row.employeeNo ? ` · ${row.employeeNo}` : '' }}</span>
                </div>
              </td>
              <td><span class="badge" :class="opTone(row)">{{ opText(row) }}</span></td>
              <td><span class="summary-cell">{{ row.operationDescription || '—' }}</span></td>
              <td class="nowrap" style="font-size: 12px; font-variant-numeric: tabular-nums">{{ row.ipAddress || '—' }}</td>
              <td style="font-size: 12px" :title="row.userAgent || ''">{{ deviceOf(row.userAgent) }}</td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>

    <div v-if="isEmpty" class="empty">
      <div class="empty-mark"><AppIcon name="shield" :size="20" /></div>
      <div class="empty-title">没有符合条件的操作记录</div>
      <div class="empty-desc">换个人名或时间范围试试</div>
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
  </div>
</template>
