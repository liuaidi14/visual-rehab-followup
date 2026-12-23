<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../AppIcon.vue'
import AppModal from '../AppModal.vue'
import Pager from '../Pager.vue'
import { hospitalApi } from '../../lib/api'
import { usePagedQuery } from '../../composables/usePagedQuery'
import { toast } from '../../stores/toast'
import { fmtDateTime, regionLabel } from '../../lib/format'

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize } =
  usePagedQuery(hospitalApi.page, { keyword: '', status: '' }, { pageSize: 10 })

const formOpen = ref(false)
const editing = ref(null)
const formError = ref('')
const busy = ref(false)

const emptyForm = () => ({
  hospitalName: '',
  regionCode: '',
  address: '',
  contactName: '',
  contactPhone: '',
  status: 1,
})
const form = reactive(emptyForm())

let searchTimer = null

function openCreate() {
  editing.value = null
  Object.assign(form, emptyForm())
  formError.value = ''
  formOpen.value = true
}

function openEdit(row) {
  editing.value = row
  Object.assign(form, {
    hospitalName: row.hospitalName || '',
    regionCode: row.regionCode || '',
    address: row.address || '',
    contactName: row.contactName || '',
    contactPhone: row.contactPhone || '',
    status: row.status ?? 1,
  })
  formError.value = ''
  formOpen.value = true
}

async function submitForm() {
  if (!form.hospitalName.trim()) {
    formError.value = '请填写医院名称'
    return
  }
  // 医院必须精确到区县：区域经理按编码前缀匹配，空编码会让该院患者进「未分配」
  if (!/^\d{6}$/.test(String(form.regionCode || '').trim())) {
    formError.value = '区域编码须为 6 位区县行政区划码，如 110101'
    return
  }
  busy.value = true
  formError.value = ''
  try {
    if (editing.value) {
      await hospitalApi.update(editing.value.id, { ...form })
      toast.success('医院信息已更新')
    } else {
      await hospitalApi.create({ ...form })
      toast.success('医院已新增')
    }
    formOpen.value = false
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    busy.value = false
  }
}

async function remove(row) {
  if (!window.confirm(`删除「${row.hospitalName}」？如果名下还有患者，系统会拒绝删除。`)) return
  try {
    await hospitalApi.remove(row.id)
    toast.success('已删除')
    await load()
  } catch (e) {
    toast.error(e.message || '删除失败')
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
  () => filters.status,
  () => search()
)

onMounted(load)
</script>

<template>
  <div class="panel">
    <div class="toolbar">
      <label class="search-box">
        <AppIcon name="search" :size="15" />
        <input v-model="filters.keyword" class="input" placeholder="医院名称 / 联系人" />
      </label>
      <select v-model="filters.status" class="control">
        <option value="">全部状态</option>
        <option :value="1">启用中</option>
        <option :value="0">已停用</option>
      </select>

      <div class="grow" />

      <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
      </button>
      <button class="btn btn-primary" @click="openCreate">
        <AppIcon name="plus" :size="15" />
        新增医院
      </button>
    </div>

    <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th style="min-width: 200px">医院名称</th>
            <th style="min-width: 96px">区域编码</th>
            <th style="min-width: 190px">地址</th>
            <th style="min-width: 118px">联系人</th>
            <th style="min-width: 116px">联系电话</th>
            <th style="width: 84px">患者数</th>
            <th style="width: 84px">状态</th>
            <th style="width: 120px" />
          </tr>
        </thead>
        <tbody>
          <template v-if="loading">
            <tr v-for="n in 6" :key="`sk-${n}`">
              <td colspan="8"><div class="skeleton" style="height: 18px" /></td>
            </tr>
          </template>
          <template v-else>
            <tr v-for="row in list" :key="row.id">
              <td>
                <div class="cell-main">
                  <span class="cell-title">{{ row.hospitalName }}</span>
                  <span class="cell-sub">建档 {{ fmtDateTime(row.createTime) }}</span>
                </div>
              </td>
              <td class="nowrap" style="font-size: 12.5px">
                <div class="cell-main">
                  <span class="cell-title" style="font-weight: 500">{{ regionLabel(row.regionCode) }}</span>
                  <span class="cell-sub">{{ row.regionCode || '未设置' }}</span>
                </div>
              </td>
              <td style="font-size: 12.5px">{{ row.address || '—' }}</td>
              <td style="font-size: 12.5px">{{ row.contactName || '—' }}</td>
              <td class="nowrap" style="font-size: 12.5px">{{ row.contactPhone || '—' }}</td>
              <td class="num">{{ row.patientCount ?? 0 }}</td>
              <td>
                <span class="badge" :class="Number(row.status) === 1 ? 'badge-teal' : 'badge-outline'">
                  {{ Number(row.status) === 1 ? '启用中' : '已停用' }}
                </span>
              </td>
              <td>
                <div class="table-actions">
                  <button class="btn btn-quiet btn-sm" @click="openEdit(row)">编辑</button>
                  <button class="btn btn-quiet btn-sm danger-text" @click="remove(row)">删除</button>
                </div>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>

    <div v-if="isEmpty" class="empty">
      <div class="empty-mark"><AppIcon name="activity" :size="20" /></div>
      <div class="empty-title">还没有医院</div>
      <div class="empty-desc">先添加合作医院，患者建档时就能归到对应机构</div>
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

    <AppModal
      :open="formOpen"
      :title="editing ? '编辑医院' : '新增医院'"
      desc="医院信息同时用于数据隔离和统计对比"
      width="560px"
      @close="formOpen = false"
    >
      <div class="form-grid">
        <label class="field span-2">
          <span class="label">医院名称 <em>*</em></span>
          <input v-model="form.hospitalName" class="input" placeholder="如：市第一人民医院眼科" />
        </label>
        <label class="field">
          <span class="label">区域编码 <em>*</em></span>
          <input v-model="form.regionCode" class="input" placeholder="6 位区县码，如 110101" maxlength="6" />
          <span class="hint">须精确到区县，区域经理按前缀匹配管辖范围（11=北京全市，1101=北京市辖区）</span>
        </label>
        <label class="field">
          <span class="label">状态</span>
          <select v-model="form.status" class="select">
            <option :value="1">启用</option>
            <option :value="0">停用</option>
          </select>
        </label>
        <label class="field span-2">
          <span class="label">地址</span>
          <input v-model="form.address" class="input" placeholder="详细地址" />
        </label>
        <label class="field">
          <span class="label">联系人</span>
          <input v-model="form.contactName" class="input" placeholder="科室对接人" />
        </label>
        <label class="field">
          <span class="label">联系电话</span>
          <input v-model="form.contactPhone" class="input" placeholder="座机或手机" />
        </label>
      </div>
      <div v-if="formError" class="form-error" style="margin-top: 13px">{{ formError }}</div>
      <template #footer>
        <button class="btn btn-ghost" @click="formOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitForm">
          <span v-if="busy" class="spinner" />
          {{ busy ? '保存中' : '保存' }}
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.label em {
  color: var(--crisis);
  font-style: normal;
}
.danger-text {
  color: var(--crisis);
}
</style>
