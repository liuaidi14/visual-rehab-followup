<script setup>
import { ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  open: { type: Boolean, default: false },
  title: { type: String, default: '' },
  desc: { type: String, default: '' },
  label: { type: String, default: '处理说明' },
  placeholder: { type: String, default: '简单记录本次处置，会写入预警处理备注' },
  confirmText: { type: String, default: '确认' },
  tone: { type: String, default: 'primary' },
  required: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
})
const emit = defineEmits(['close', 'confirm'])

const text = ref('')
const error = ref('')

watch(
  () => props.open,
  (open) => {
    if (open) {
      text.value = ''
      error.value = ''
    }
  }
)

function confirm() {
  if (props.required && !text.value.trim()) {
    error.value = '请填写说明后再提交'
    return
  }
  emit('confirm', text.value.trim())
}
</script>

<template>
  <AppModal :open="open" :title="title" :desc="desc" width="440px" @close="emit('close')">
    <div class="field">
      <label class="label">{{ label }}</label>
      <textarea
        v-model="text"
        class="textarea"
        :placeholder="placeholder"
        maxlength="200"
        @input="error = ''"
      />
      <div class="row">
        <span class="hint" :class="{ 'is-error': error }">{{ error || '选填 · 最多 200 字' }}</span>
        <span class="hint">{{ text.length }}/200</span>
      </div>
    </div>

    <template #footer>
      <button class="btn btn-ghost" @click="emit('close')">取消</button>
      <button
        class="btn"
        :class="tone === 'danger' ? 'btn-danger' : 'btn-primary'"
        :disabled="loading"
        @click="confirm"
      >
        <AppIcon v-if="loading" name="refresh" :size="15" class="spin" />
        {{ confirmText }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
}
.is-error {
  color: var(--crisis);
}
</style>
