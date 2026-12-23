<script setup>
import { computed, reactive, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import { hospitalApi, patientApi } from '../lib/api'
import { toast } from '../stores/toast'
import { session } from '../stores/session'

const props = defineProps({
  open: { type: Boolean, default: false },
  /** null 表示新增 */
  patient: { type: Object, default: null },
})
const emit = defineEmits(['close', 'saved'])

const isAdmin = computed(() => Number(session.user?.role) === 4)

const SOURCES = ['门诊', '住院', '社区转介', '线上咨询', '家属陪同']
const BELONG = [
  { value: 1, label: '公司' },
  { value: 2, label: '医生' },
  { value: 3, label: '顾问' },
]
const STATUS = [
  { value: 1, label: '待随访' },
  { value: 2, label: '随访中' },
  { value: 3, label: '已随访' },
  { value: 4, label: '流失预警' },
]

const form = reactive({
  realName: '',
  phone: '',
  birthDate: '',
  idCardNo: '',
  primaryDisease: '',
  secondaryDisease: '',
  source: '门诊',
  belongStatus: 1,
  followupStatus: 1,
  nextFollowupDate: '',
  hospitalId: '',
  remark: '',
})

const hospitals = ref([])
const busy = ref(false)
const error = ref('')

const isEdit = computed(() => Boolean(props.patient?.id))

watch(
  () => props.open,
  async (open) => {
    if (!open) return
    error.value = ''
    busy.value = false
    const p = props.patient || {}
    form.realName = p.realName || ''
    form.phone = p.phone && !p.phone.includes('*') ? p.phone : ''
    form.birthDate = p.birthDate || ''
    form.idCardNo = p.idCardNo && !p.idCardNo.includes('*') ? p.idCardNo : ''
    form.primaryDisease = p.primaryDisease || ''
    form.secondaryDisease = p.secondaryDisease || ''
    form.source = p.source || '门诊'
    form.belongStatus = p.belongStatus || 1
    form.followupStatus = p.followupStatus || 1
    form.nextFollowupDate = p.nextFollowupDate || ''
    form.hospitalId = p.hospitalId || ''
    form.remark = p.remark || ''

    if (isAdmin.value && !hospitals.value.length) {
      try {
        hospitals.value = (await hospitalApi.options()) || []
      } catch {
        /* 医院列表失败不阻塞表单 */
      }
    }
  }
)

async function submit() {
  error.value = ''
  if (!form.realName.trim()) {
    error.value = '请填写患者姓名'
    return
  }
  if (!/^1\d{10}$/.test(form.phone)) {
    error.value = '请填写 11 位手机号'
    return
  }
  if (!form.primaryDisease.trim()) {
    error.value = '请填写主诊断'
    return
  }

  busy.value = true
  const payload = {
    realName: form.realName.trim(),
    phone: form.phone.trim(),
    birthDate: form.birthDate || null,
    idCardNo: form.idCardNo.trim() || null,
    primaryDisease: form.primaryDisease.trim(),
    secondaryDisease: form.secondaryDisease.trim() || null,
    source: form.source,
    belongStatus: Number(form.belongStatus),
    followupStatus: Number(form.followupStatus),
    nextFollowupDate: form.nextFollowupDate || null,
    hospitalId: form.hospitalId ? Number(form.hospitalId) : null,
    remark: form.remark.trim() || null,
  }
  try {
    if (isEdit.value) {
      await patientApi.update(props.patient.id, payload)
      toast.success('患者信息已更新')
    } else {
      await patientApi.create(payload)
      toast.success('患者已建档')
    }
    emit('saved')
    emit('close')
  } catch (e) {
    error.value = e.message || '保存失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <AppModal
    :open="open"
    :title="isEdit ? '编辑患者档案' : '新建患者档案'"
    :desc="isEdit ? '手机号、身份证留空表示不修改已脱敏的字段' : '建档后可在档案抽屉里登记随访与量表评测'"
    width="560px"
    @close="emit('close')"
  >
    <div v-if="error" class="form-error" style="margin-bottom: 12px">{{ error }}</div>

    <div class="form-grid">
      <div class="field">
        <label class="label">姓名 <em class="req">*</em></label>
        <input v-model="form.realName" class="input" placeholder="患者姓名" />
      </div>
      <div class="field">
        <label class="label">手机号 <em class="req">*</em></label>
        <input v-model="form.phone" class="input" placeholder="11 位手机号" maxlength="11" />
      </div>
      <div class="field">
        <label class="label">出生日期</label>
        <input v-model="form.birthDate" class="input" type="date" />
      </div>
      <div class="field">
        <label class="label">身份证号</label>
        <input v-model="form.idCardNo" class="input" placeholder="选填" maxlength="18" />
      </div>
      <div class="field">
        <label class="label">主诊断 <em class="req">*</em></label>
        <input v-model="form.primaryDisease" class="input" placeholder="如 弱视（左眼）" />
      </div>
      <div class="field">
        <label class="label">次要诊断</label>
        <input v-model="form.secondaryDisease" class="input" placeholder="选填" />
      </div>
      <div class="field">
        <label class="label">患者来源</label>
        <select v-model="form.source" class="select">
          <option v-for="s in SOURCES" :key="s" :value="s">{{ s }}</option>
        </select>
      </div>
      <div class="field">
        <label class="label">下次随访</label>
        <input v-model="form.nextFollowupDate" class="input" type="date" />
      </div>
      <div class="field">
        <label class="label">归属</label>
        <select v-model="form.belongStatus" class="select">
          <option v-for="b in BELONG" :key="b.value" :value="b.value">{{ b.label }}</option>
        </select>
      </div>
      <div class="field">
        <label class="label">随访状态</label>
        <select v-model="form.followupStatus" class="select">
          <option v-for="s in STATUS" :key="s.value" :value="s.value">{{ s.label }}</option>
        </select>
      </div>
      <div v-if="isAdmin" class="field span-2">
        <label class="label">所属医院</label>
        <select v-model="form.hospitalId" class="select">
          <option value="">不指定</option>
          <option v-for="h in hospitals" :key="h.id" :value="h.id">{{ h.hospitalName }}</option>
        </select>
      </div>
      <div class="field span-2">
        <label class="label">备注</label>
        <textarea v-model="form.remark" class="textarea" style="min-height: 66px" placeholder="病史、家庭支持情况等" />
      </div>
    </div>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="busy" @click="submit">
        {{ busy ? '保存中…' : isEdit ? '保存修改' : '创建档案' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.req {
  color: var(--crisis);
  font-style: normal;
}
</style>
