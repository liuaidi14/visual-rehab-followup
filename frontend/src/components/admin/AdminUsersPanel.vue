<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import AppIcon from '../AppIcon.vue'
import AppModal from '../AppModal.vue'
import Pager from '../Pager.vue'
import { adminUserApi, hospitalApi } from '../../lib/api'
import { usePagedQuery } from '../../composables/usePagedQuery'
import { toast } from '../../stores/toast'
import { accountStatusName, fmtDateTime } from '../../lib/format'

const { filters, pageNum, pageSize, list, total, pages, loading, error, isEmpty, load, search, goTo, changeSize } =
  usePagedQuery(adminUserApi.page, { keyword: '', role: '', accountStatus: '', hospitalId: '' }, { pageSize: 10 })

const ROLE_OPTIONS = [
  { value: '', label: '全部角色' },
  { value: 2, label: '随访顾问' },
  { value: 3, label: '医生' },
  { value: 5, label: '区域经理' },
  { value: 4, label: '管理员' },
]
const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 1, label: '正常' },
  { value: 0, label: '已禁用' },
  { value: 2, label: '已离职' },
]

const ROLE_TONE = { 1: 'badge-outline', 2: 'badge-teal', 3: 'badge-blue', 4: 'badge-amber', 5: 'badge-purple' }
const ROLE_TEXT = { 1: '患者', 2: '随访顾问', 3: '医生', 4: '管理员', 5: '区域经理' }

const hospitals = ref([])
const formOpen = ref(false)
const editing = ref(null)
const formError = ref('')
const busy = ref(false)

const emptyForm = () => ({
  username: '',
  password: '',
  realName: '',
  phone: '',
  gender: 1,
  role: 2,
  regionCode: '',
  hospitalId: '',
  employeeNo: '',
  remark: '',
})
const form = reactive(emptyForm())

const resetOpen = ref(false)
const resetTarget = ref(null)
const resetPwd = reactive({ password: '', confirm: '' })

const resignOpen = ref(false)
const resignTarget = ref(null)
const resignForm = reactive({ transferToUserId: '', reason: '' })

let searchTimer = null

const statusTone = (s) => (Number(s) === 1 ? 'badge-teal' : Number(s) === 2 ? 'badge-outline' : 'badge-red')

function openCreate() {
  editing.value = null
  Object.assign(form, emptyForm())
  formError.value = ''
  formOpen.value = true
}

function openEdit(row) {
  editing.value = row
  Object.assign(form, {
    username: row.username || '',
    password: '',
    realName: row.realName || '',
    phone: row.phone || '',
    gender: row.gender ?? 1,
    role: row.role ?? 2,
    regionCode: row.regionCode || '',
    hospitalId: row.hospitalId ?? '',
    employeeNo: row.employeeNo || '',
    remark: row.remark || '',
  })
  formError.value = ''
  formOpen.value = true
}

async function submitForm() {
  if (!form.realName.trim()) {
    formError.value = '请填写姓名'
    return
  }
  if (!editing.value) {
    if (!form.username.trim()) {
      formError.value = '请填写登录账号'
      return
    }
    if (!form.password || form.password.length < 6) {
      formError.value = '初始密码至少 6 位'
      return
    }
  }
  if (Number(form.role) === 5 && !String(form.regionCode || '').trim()) {
    formError.value = '区域经理必须填写管辖区域编码'
    return
  }
  busy.value = true
  formError.value = ''
  const payload = {
    ...form,
    hospitalId: form.hospitalId === '' ? null : Number(form.hospitalId),
    password: form.password || undefined,
  }
  try {
    if (editing.value) {
      await adminUserApi.update(editing.value.id, payload)
      toast.success('账号信息已更新')
    } else {
      await adminUserApi.create(payload)
      toast.success('账号已创建')
    }
    formOpen.value = false
    await load()
  } catch (e) {
    formError.value = e.message || '保存失败'
  } finally {
    busy.value = false
  }
}

async function toggleStatus(row) {
  const next = Number(row.accountStatus) === 1 ? 0 : 1
  const verb = next === 1 ? '启用' : '禁用'
  if (!window.confirm(`${verb}账号「${row.realName || row.username}」？`)) return
  try {
    await adminUserApi.setStatus(row.id, next)
    row.accountStatus = next
    toast.success(`已${verb}`)
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

function openReset(row) {
  resetTarget.value = row
  resetPwd.password = ''
  resetPwd.confirm = ''
  formError.value = ''
  resetOpen.value = true
}

async function submitReset() {
  if (!resetPwd.password || resetPwd.password.length < 6) {
    formError.value = '新密码至少 6 位'
    return
  }
  if (resetPwd.password !== resetPwd.confirm) {
    formError.value = '两次输入的密码不一致'
    return
  }
  busy.value = true
  try {
    await adminUserApi.resetPassword(resetTarget.value.id, resetPwd.password)
    toast.success('密码已重置')
    resetOpen.value = false
  } catch (e) {
    formError.value = e.message || '重置失败'
  } finally {
    busy.value = false
  }
}

function openResign(row) {
  resignTarget.value = row
  resignForm.transferToUserId = ''
  resignForm.reason = ''
  formError.value = ''
  resignOpen.value = true
}

async function submitResign() {
  busy.value = true
  try {
    const msg = await adminUserApi.resign(resignTarget.value.id, {
      transferToUserId: resignForm.transferToUserId === '' ? null : Number(resignForm.transferToUserId),
      reason: resignForm.reason || undefined,
    })
    toast.success(typeof msg === 'string' ? msg : '离职处理完成')
    resignOpen.value = false
    await load()
  } catch (e) {
    formError.value = e.message || '处理失败'
  } finally {
    busy.value = false
  }
}

const transferOptions = computed(() =>
  list.value.filter((u) => u.id !== resignTarget.value?.id && Number(u.role) !== 1 && Number(u.accountStatus) === 1)
)

watch(
  () => filters.keyword,
  () => {
    clearTimeout(searchTimer)
    searchTimer = setTimeout(search, 320)
  }
)

watch(
  () => [filters.role, filters.accountStatus, filters.hospitalId],
  () => search()
)

onMounted(async () => {
  await load()
  try {
    hospitals.value = (await hospitalApi.options()) || []
  } catch {
    /* 下拉失败不影响列表 */
  }
})
</script>

<template>
  <div class="panel">
    <div class="toolbar">
      <label class="search-box">
        <AppIcon name="search" :size="15" />
        <input v-model="filters.keyword" class="input" placeholder="账号 / 姓名 / 手机号 / 工号" />
      </label>
      <select v-model="filters.role" class="control">
        <option v-for="o in ROLE_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
      </select>
      <select v-model="filters.accountStatus" class="control">
        <option v-for="o in STATUS_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
      </select>
      <select v-if="hospitals.length" v-model="filters.hospitalId" class="control">
        <option value="">全部医院</option>
        <option v-for="h in hospitals" :key="h.id" :value="h.id">{{ h.hospitalName }}</option>
      </select>

      <div class="grow" />

      <button class="icon-btn" title="刷新" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="16" :class="{ spin: loading }" />
      </button>
      <button class="btn btn-primary" @click="openCreate">
        <AppIcon name="plus" :size="15" />
        新建账号
      </button>
    </div>

    <div v-if="error" class="form-error" style="margin: 14px">{{ error }}</div>

    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th style="min-width: 156px">账号</th>
            <th style="min-width: 92px">角色</th>
            <th style="min-width: 130px">医院 / 工号</th>
            <th style="min-width: 118px">联系电话</th>
            <th style="min-width: 78px">状态</th>
            <th style="min-width: 132px">最近登录</th>
            <th style="width: 176px" />
          </tr>
        </thead>
        <tbody>
          <template v-if="loading">
            <tr v-for="n in 6" :key="`sk-${n}`">
              <td colspan="7"><div class="skeleton" style="height: 18px" /></td>
            </tr>
          </template>
          <template v-else>
            <tr v-for="row in list" :key="row.id">
              <td>
                <div class="cell-main">
                  <span class="cell-title">{{ row.realName || row.username }}</span>
                  <span class="cell-sub">@{{ row.username }}</span>
                </div>
              </td>
              <td>
                <span class="badge" :class="ROLE_TONE[row.role]">{{ ROLE_TEXT[row.role] || '未知' }}</span>
              </td>
              <td>
                <div class="cell-main">
                  <span style="font-size: 12.5px">{{ row.hospitalName || '—' }}</span>
                  <span v-if="row.employeeNo" class="cell-sub">{{ row.employeeNo }}</span>
                </div>
              </td>
              <td class="nowrap" style="font-size: 12.5px">{{ row.phone || '—' }}</td>
              <td>
                <span class="badge" :class="statusTone(row.accountStatus)">{{ accountStatusName(row.accountStatus) }}</span>
              </td>
              <td class="nowrap" style="font-size: 12px; color: var(--muted)">
                {{ row.lastLoginTime ? fmtDateTime(row.lastLoginTime) : '从未登录' }}
              </td>
              <td>
                <div class="table-actions">
                  <button class="btn btn-quiet btn-sm" @click="openEdit(row)">编辑</button>
                  <button class="btn btn-quiet btn-sm" @click="openReset(row)">重置密码</button>
                  <button
                    v-if="Number(row.accountStatus) !== 2"
                    class="btn btn-quiet btn-sm"
                    @click="toggleStatus(row)"
                  >
                    {{ Number(row.accountStatus) === 1 ? '禁用' : '启用' }}
                  </button>
                  <button
                    v-if="Number(row.accountStatus) !== 2 && Number(row.role) !== 1"
                    class="btn btn-quiet btn-sm danger-text"
                    @click="openResign(row)"
                  >
                    离职
                  </button>
                </div>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>

    <div v-if="isEmpty" class="empty">
      <div class="empty-mark"><AppIcon name="users" :size="20" /></div>
      <div class="empty-title">没有匹配的账号</div>
      <div class="empty-desc">换个关键词，或清空筛选条件</div>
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
      :title="editing ? '编辑账号' : '新建账号'"
      :desc="editing ? `@${editing.username}` : '账号创建后可直接用初始密码登录'"
      width="560px"
      @close="formOpen = false"
    >
      <div class="form-grid">
        <label class="field">
          <span class="label">姓名 <em>*</em></span>
          <input v-model="form.realName" class="input" placeholder="真实姓名" />
        </label>
        <label class="field">
          <span class="label">登录账号 <em v-if="!editing">*</em></span>
          <input v-model="form.username" class="input" :disabled="Boolean(editing)" placeholder="字母数字组合" />
        </label>
        <label class="field">
          <span class="label">角色</span>
          <select v-model="form.role" class="select">
            <option :value="2">随访顾问</option>
            <option :value="3">医生</option>
            <option :value="5">区域经理</option>
            <option :value="4">管理员</option>
          </select>
        </label>
        <label v-if="Number(form.role) === 5" class="field span-2">
          <span class="label">管辖区域 <em>*</em></span>
          <input v-model="form.regionCode" class="input" placeholder="行政区划码：2 位=省 如 11，4 位=市 如 1101，6 位=区县 如 110101" />
          <span class="hint">按编码前缀匹配：填 11 = 北京全市，填 1101 = 北京市辖区，填 110101 = 东城区。该区域内必须已有医院。</span>
        </label>
        <label class="field">
          <span class="label">手机号</span>
          <input v-model="form.phone" class="input" placeholder="11 位手机号" maxlength="11" />
        </label>
        <label class="field">
          <span class="label">所属医院</span>
          <select v-model="form.hospitalId" class="select">
            <option value="">暂不指定</option>
            <option v-for="h in hospitals" :key="h.id" :value="h.id">{{ h.hospitalName }}</option>
          </select>
        </label>
        <label class="field">
          <span class="label">工号</span>
          <input v-model="form.employeeNo" class="input" placeholder="选填" />
        </label>
        <label v-if="!editing" class="field span-2">
          <span class="label">初始密码 <em>*</em></span>
          <input v-model="form.password" class="input" type="text" placeholder="至少 6 位，建议告知本人后修改" />
        </label>
        <label class="field span-2">
          <span class="label">备注</span>
          <input v-model="form.remark" class="input" placeholder="选填" />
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

    <AppModal :open="resetOpen" title="重置密码" :desc="resetTarget ? `@${resetTarget.username}` : ''" width="420px" @close="resetOpen = false">
      <div class="form-grid" style="grid-template-columns: 1fr">
        <label class="field">
          <span class="label">新密码</span>
          <input v-model="resetPwd.password" class="input" type="text" placeholder="至少 6 位" />
        </label>
        <label class="field">
          <span class="label">确认新密码</span>
          <input v-model="resetPwd.confirm" class="input" type="text" placeholder="再输一次" />
        </label>
      </div>
      <div v-if="formError" class="form-error" style="margin-top: 13px">{{ formError }}</div>
      <p class="form-note" style="margin-top: 12px">重置后原密码立即失效，请提醒对方尽快自行修改。</p>
      <template #footer>
        <button class="btn btn-ghost" @click="resetOpen = false">取消</button>
        <button class="btn btn-primary" :disabled="busy" @click="submitReset">
          <span v-if="busy" class="spinner" />
          确认重置
        </button>
      </template>
    </AppModal>

    <AppModal
      :open="resignOpen"
      title="离职处理"
      :desc="resignTarget ? `${resignTarget.realName} · 名下患者将转移` : ''"
      width="480px"
      @close="resignOpen = false"
    >
      <div class="form-grid" style="grid-template-columns: 1fr">
        <label class="field">
          <span class="label">患者转移给</span>
          <select v-model="resignForm.transferToUserId" class="select">
            <option value="">收归公司（暂不指派）</option>
            <option v-for="u in transferOptions" :key="u.id" :value="u.id">
              {{ u.realName || u.username }}（{{ ROLE_TEXT[u.role] }}）
            </option>
          </select>
        </label>
        <label class="field">
          <span class="label">离职原因</span>
          <input v-model="resignForm.reason" class="input" placeholder="选填，记录在账号备注里" />
        </label>
      </div>
      <div v-if="formError" class="form-error" style="margin-top: 13px">{{ formError }}</div>
      <p class="form-note" style="margin-top: 12px">
        离职后账号会被锁定为「已离职」，无法登录；名下患者与随访数据保留，便于交接追溯。
      </p>
      <template #footer>
        <button class="btn btn-ghost" @click="resignOpen = false">取消</button>
        <button class="btn btn-danger" :disabled="busy" @click="submitResign">
          <span v-if="busy" class="spinner" />
          确认离职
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
