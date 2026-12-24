<script setup>
import { onMounted, reactive, ref } from 'vue'
import AppIcon from '../AppIcon.vue'
import { alertRuleApi } from '../../lib/api'
import { toast } from '../../stores/toast'
import { alertTypeName, fmtDateTime } from '../../lib/format'

const rules = ref([])
const loading = ref(false)
const savingId = ref(null)
const drafts = reactive({})
const errors = reactive({})

const HANDLE_NOTE = '依据说明要求如实填写：业务口径 / 文献出处 / 工程设定待访谈校准，不要伪称指南阈值。'

async function load() {
  loading.value = true
  try {
    const list = (await alertRuleApi.list()) || []
    rules.value = list
    for (const r of list) {
      drafts[r.id] = {
        paramsJson: r.paramsJson || '{}',
        basisText: r.basisText || '',
        basisSource: r.basisSource || '',
        alertLevel: r.alertLevel ?? 2,
        enabled: r.enabled ?? 1,
      }
      errors[r.id] = ''
    }
  } catch (e) {
    toast.error(e.message || '规则加载失败')
  } finally {
    loading.value = false
  }
}

function pretty(id) {
  const d = drafts[id]
  if (!d) return
  try {
    d.paramsJson = JSON.stringify(JSON.parse(d.paramsJson), null, 2)
  } catch {
    errors[id] = '当前内容不是合法 JSON，无法格式化'
  }
}

async function save(rule) {
  const d = drafts[rule.id]
  if (!d) return
  errors[rule.id] = ''
  try {
    JSON.parse(d.paramsJson)
  } catch {
    errors[rule.id] = '阈值/权重必须是合法 JSON 对象'
    return
  }
  if (!d.basisText.trim()) {
    errors[rule.id] = '依据说明不能为空'
    return
  }
  savingId.value = rule.id
  try {
    await alertRuleApi.update(rule.id, {
      paramsJson: d.paramsJson,
      basisText: d.basisText.trim(),
      basisSource: d.basisSource.trim(),
      alertLevel: Number(d.alertLevel),
      enabled: Number(d.enabled),
    })
    toast.success('规则已保存，60 秒内生效（缓存失效后）')
    await load()
  } catch (e) {
    errors[rule.id] = e.message || '保存失败'
  } finally {
    savingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="panel">
    <div class="rule-head">
      <p class="rule-note">
        <AppIcon name="info" :size="14" />
        这里维护预警规则阈值 / 权重 / 切点与依据。原代码把阈值写死在 Java 常量里，现在统一收敛到 alert_rules 表（后台可改、可停用、可追溯依据）。
        {{ HANDLE_NOTE }}
      </p>
      <button class="btn btn-ghost btn-sm" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="14" :class="{ spin: loading }" />
        刷新
      </button>
    </div>

    <div class="rule-list">
      <div v-if="loading" class="ops-empty">加载中…</div>
      <article v-for="r in rules" v-else :key="r.id" class="rule-card" :class="{ 'is-off': Number(drafts[r.id]?.enabled) !== 1 }">
        <div class="rule-top">
          <div class="rule-title">
            <strong>{{ r.ruleName }}</strong>
            <span class="badge badge-outline">{{ r.ruleCode }}</span>
          </div>
          <div class="rule-badges">
            <span class="badge badge-outline">{{ alertTypeName(r.alertType) }}</span>
            <span class="badge" :class="Number(drafts[r.id]?.enabled) === 1 ? 'badge-teal' : 'badge-outline'">
              {{ Number(drafts[r.id]?.enabled) === 1 ? '启用中' : '已停用' }}
            </span>
            <span class="update-time">{{ fmtDateTime(r.updateTime) }}</span>
          </div>
        </div>

        <div v-if="drafts[r.id]" class="rule-body">
          <label class="field">
            <span class="label">阈值 / 权重 JSON
              <button type="button" class="link-btn" @click="pretty(r.id)">格式化</button>
            </span>
            <textarea v-model="drafts[r.id].paramsJson" class="textarea mono" rows="6" spellcheck="false" />
          </label>
          <div class="rule-grid">
            <label class="field">
              <span class="label">预警等级</span>
              <select v-model="drafts[r.id].alertLevel" class="select">
                <option :value="1">1 · 普通</option>
                <option :value="2">2 · 重要</option>
                <option :value="3">3 · 紧急</option>
              </select>
            </label>
            <label class="field">
              <span class="label">启用状态</span>
              <select v-model="drafts[r.id].enabled" class="select">
                <option :value="1">启用</option>
                <option :value="0">停用（扫描跳过该规则）</option>
              </select>
            </label>
            <label class="field">
              <span class="label">依据出处</span>
              <input v-model="drafts[r.id].basisSource" class="input" placeholder="如：需求对齐 v1.7 / 文献 / 待访谈校准" />
            </label>
          </div>
          <label class="field">
            <span class="label">依据说明（必填）</span>
            <textarea v-model="drafts[r.id].basisText" class="textarea" rows="3" />
          </label>
          <div v-if="errors[r.id]" class="form-error">{{ errors[r.id] }}</div>
          <div class="rule-foot">
            <button class="btn btn-primary btn-sm" :disabled="savingId === r.id" @click="save(r)">
              <span v-if="savingId === r.id" class="spinner" />
              {{ savingId === r.id ? '保存中' : '保存规则' }}
            </button>
          </div>
        </div>
      </article>
      <div v-if="!loading && !rules.length" class="ops-empty">
        还没有规则：请先执行 backend/docs/schema_upgrade_v1.8.sql 初始化 alert_rules 种子数据
      </div>
    </div>
  </div>
</template>

<style scoped>
.rule-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px 0;
}
.rule-note {
  flex: 1;
  display: flex;
  align-items: flex-start;
  gap: 6px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
  padding: 9px 11px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
}
.rule-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 14px;
}
.rule-card {
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--surface);
}
.rule-card.is-off {
  background: var(--surface-2);
}
.rule-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.rule-title {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  font-size: 13px;
}
.rule-badges {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.update-time {
  font-size: 11px;
  color: var(--muted-2);
}
.rule-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.rule-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.link-btn {
  margin-left: 8px;
  border: none;
  background: none;
  color: var(--primary-ink);
  font-size: 11px;
  cursor: pointer;
  padding: 0;
}
.rule-foot {
  display: flex;
  justify-content: flex-end;
}
.ops-empty {
  font-size: 12px;
  color: var(--muted);
  padding: 10px 0;
}
@media (max-width: 760px) {
  .rule-grid {
    grid-template-columns: 1fr;
  }
}
</style>
