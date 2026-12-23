<script setup>
import { computed, ref } from 'vue'
import AppIcon from '../components/AppIcon.vue'
import AdminUsersPanel from '../components/admin/AdminUsersPanel.vue'
import AdminFaqPanel from '../components/admin/AdminFaqPanel.vue'
import AdminHospitalsPanel from '../components/admin/AdminHospitalsPanel.vue'
import AdminAuditPanel from '../components/admin/AdminAuditPanel.vue'

const TABS = [
  { key: 'users', label: '账号管理', icon: 'users', desc: '顾问 / 医生 / 管理员' },
  { key: 'faq', label: 'AI 知识库', icon: 'sparkles', desc: '离线兜底问答' },
  { key: 'hospitals', label: '医院机构', icon: 'activity', desc: '数据隔离与对比' },
  { key: 'audit', label: '操作日志', icon: 'shield', desc: '防飞单审计' },
]

const tab = ref('users')
const current = computed(() => TABS.find((t) => t.key === tab.value) || TABS[0])

// 首次切到某个页签才挂载，避免进页面就连发三个列表请求
const visited = ref(new Set(['users']))
function select(key) {
  tab.value = key
  visited.value.add(key)
}
</script>

<template>
  <div class="page">
    <div class="admin-head">
      <div class="seg">
        <button
          v-for="t in TABS"
          :key="t.key"
          class="seg-item admin-tab"
          :class="{ 'is-active': tab === t.key }"
          @click="select(t.key)"
        >
          <AppIcon :name="t.icon" :size="15" />
          <span class="admin-tab-text">
            <strong>{{ t.label }}</strong>
            <em>{{ t.desc }}</em>
          </span>
        </button>
      </div>
    </div>

    <AdminUsersPanel v-if="visited.has('users')" v-show="tab === 'users'" />
    <AdminFaqPanel v-if="visited.has('faq')" v-show="tab === 'faq'" />
    <AdminHospitalsPanel v-if="visited.has('hospitals')" v-show="tab === 'hospitals'" />
    <AdminAuditPanel v-if="visited.has('audit')" v-show="tab === 'audit'" />
  </div>
</template>

<style scoped>
.admin-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.seg {
  width: 100%;
  max-width: 900px;
}
.admin-tab {
  flex: 1;
  height: auto;
  padding: 8px 12px;
  gap: 8px;
  justify-content: flex-start;
}
.admin-tab-text {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.3;
}
.admin-tab-text strong {
  font-size: 12.5px;
  font-weight: 600;
}
.admin-tab-text em {
  font-size: 10.5px;
  font-style: normal;
  color: var(--muted-2);
}
.admin-tab.is-active .admin-tab-text em {
  color: var(--primary);
  opacity: 0.8;
}
@media (max-width: 700px) {
  .admin-tab-text em {
    display: none;
  }
  .admin-tab {
    justify-content: center;
  }
}
</style>
