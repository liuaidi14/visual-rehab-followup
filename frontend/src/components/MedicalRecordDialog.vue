<script setup>
import { computed, reactive, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import AppIcon from './AppIcon.vue'
import { fileApi, medicalApi } from '../lib/api'
import { toast } from '../stores/toast'

const props = defineProps({
  open: { type: Boolean, default: false },
  /** 所属患者，必填 */
  patient: { type: Object, default: null },
  /** 传入则为编辑 */
  record: { type: Object, default: null },
})
const emit = defineEmits(['close', 'saved'])

/** 需求：病历上传要能选类型，方便医生按类型筛选查看 */
const RECORD_TYPES = ['验光单', '眼底照', '诊断证明', '训练记录', '复查报告', '其他']

const form = reactive({
  recordType: '验光单',
  visitDate: '',
  diagnosis: '',
  prescription: '',
  visualAcuityLeft: '',
  visualAcuityRight: '',
  intraocularPressure: '',
  notes: '',
})
const images = ref([])
const uploading = ref(false)
const busy = ref(false)
const error = ref('')
const fileInput = ref(null)

function nowInput() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}`
}

watch(
  () => props.open,
  (open) => {
    if (!open) return
    error.value = ''
    busy.value = false
    uploading.value = false
    const r = props.record
    form.recordType = r?.recordType || '验光单'
    form.visitDate = r?.visitDate ? String(r.visitDate).slice(0, 16) : nowInput()
    form.diagnosis = r?.diagnosis || ''
    form.prescription = r?.prescription || ''
    form.visualAcuityLeft = r?.visualAcuityLeft ?? ''
    form.visualAcuityRight = r?.visualAcuityRight ?? ''
    form.intraocularPressure = r?.intraocularPressure || ''
    form.notes = r?.notes || ''
    images.value = r?.imageUrls ? [...r.imageUrls] : []
  }
)

const title = computed(() => (props.record ? '编辑病历' : '上传病历'))

async function pickFiles(event) {
  const files = Array.from(event.target.files || [])
  if (!files.length) return
  uploading.value = true
  error.value = ''
  try {
    for (const f of files) {
      if (f.size > 20 * 1024 * 1024) {
        error.value = `${f.name} 超过 20MB，已跳过`
        continue
      }
      const url = await fileApi.upload(f, 'medical')
      if (url) images.value.push(url)
    }
  } catch (e) {
    error.value = e.message || '上传失败'
  } finally {
    uploading.value = false
    if (fileInput.value) fileInput.value.value = ''
  }
}

function removeImage(i) {
  images.value.splice(i, 1)
}

async function submit() {
  error.value = ''
  if (!props.patient?.id) {
    error.value = '缺少患者信息'
    return
  }
  if (!form.diagnosis.trim() && !images.value.length) {
    error.value = '诊断和病历图片至少填一项'
    return
  }
  const num = (v) => (v === '' || v === null || v === undefined ? null : Number(v))
  busy.value = true
  try {
    const payload = {
      patientId: props.patient.id,
      recordType: form.recordType,
      visitDate: form.visitDate ? `${form.visitDate}:00` : null,
      diagnosis: form.diagnosis.trim() || null,
      prescription: form.prescription.trim() || null,
      visualAcuityLeft: num(form.visualAcuityLeft),
      visualAcuityRight: num(form.visualAcuityRight),
      intraocularPressure: form.intraocularPressure.trim() || null,
      imageUrls: images.value,
      notes: form.notes.trim() || null,
      status: 1,
    }
    if (props.record?.id) {
      await medicalApi.update(props.record.id, payload)
      toast.success('病历已更新')
    } else {
      await medicalApi.create(payload)
      toast.success('病历已归档')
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
    :title="title"
    desc="拍照上传病历原件，同时补录关键指标，后续看板与科研导出都依赖这些结构化数据"
    width="600px"
    @close="emit('close')"
  >
    <div v-if="error" class="form-error" style="margin-bottom: 12px">{{ error }}</div>

    <div class="form-grid">
      <div class="field">
        <label class="label">病历类型</label>
        <select v-model="form.recordType" class="input">
          <option v-for="t in RECORD_TYPES" :key="t" :value="t">{{ t }}</option>
        </select>
      </div>
      <div class="field">
        <label class="label">就诊 / 检查时间</label>
        <input v-model="form.visitDate" class="input" type="datetime-local" />
      </div>

      <div class="field span-2">
        <label class="label">诊断</label>
        <input v-model="form.diagnosis" class="input" placeholder="如：双眼屈光不正性弱视" />
      </div>

      <div class="field">
        <label class="label">左眼视力</label>
        <input v-model="form.visualAcuityLeft" class="input" type="number" step="0.01" placeholder="0.6" />
      </div>
      <div class="field">
        <label class="label">右眼视力</label>
        <input v-model="form.visualAcuityRight" class="input" type="number" step="0.01" placeholder="0.8" />
      </div>

      <div class="field span-2">
        <label class="label">眼压</label>
        <input v-model="form.intraocularPressure" class="input" placeholder="如：16 / 17 mmHg" />
      </div>

      <div class="field span-2">
        <label class="label">训练 / 治疗方案</label>
        <textarea v-model="form.prescription" class="textarea" placeholder="遮盖方案、训练频次、配镜处方等" />
      </div>

      <div class="field span-2">
        <label class="label">病历图片</label>
        <div class="uploader">
          <div v-for="(url, i) in images" :key="url + i" class="thumb">
            <img :src="url" alt="病历图片" />
            <button class="thumb-x" title="移除" @click="removeImage(i)">
              <AppIcon name="close" :size="11" />
            </button>
          </div>
          <button class="thumb thumb-add" :disabled="uploading" @click="fileInput?.click()">
            <AppIcon :name="uploading ? 'refresh' : 'plus'" :size="16" :class="{ spin: uploading }" />
            <span>{{ uploading ? '上传中' : '拍照 / 选图' }}</span>
          </button>
          <input ref="fileInput" type="file" accept="image/*" multiple hidden @change="pickFiles" />
        </div>
        <span class="hint">支持多张，单张不超过 20MB，建议直接拍验光单或眼底照片</span>
      </div>

      <div class="field span-2">
        <label class="label">备注</label>
        <input v-model="form.notes" class="input" placeholder="选填" />
      </div>
    </div>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button class="btn btn-primary" :disabled="busy || uploading" @click="submit">
        {{ busy ? '保存中…' : '保存病历' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.uploader {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.thumb {
  position: relative;
  width: 76px;
  height: 76px;
  border-radius: 10px;
  border: 1px solid var(--line);
  overflow: hidden;
  background: var(--surface-2);
}
.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.thumb-x {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 18px;
  height: 18px;
  border-radius: 99px;
  background: rgba(0, 0, 0, 0.55);
  color: #fff;
  display: grid;
  place-items: center;
}
.thumb-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 11px;
  color: var(--muted);
  border-style: dashed;
  cursor: pointer;
}
.thumb-add:hover {
  border-color: var(--primary);
  color: var(--primary);
}
</style>
