<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '../../components/AppIcon.vue'
import { portalApi } from '../../lib/api'
import { clearSession, session } from '../../stores/session'
import { toast } from '../../stores/toast'

const router = useRouter()
const loading = ref(true)
const overview = ref(null)

const name = computed(() => overview.value?.realName || session.user?.realName || '我')
const genderText = computed(() => {
  const g = Number(overview.value?.gender)
  return g === 1 ? '男' : g === 2 ? '女' : ''
})

const rows = computed(() => {
  const o = overview.value
  if (!o) return []
  return [
    { label: '病历号', value: o.medicalRecordNo || '—' },
    { label: '性别 / 年龄', value: [genderText.value, o.age ? `${o.age} 岁` : ''].filter(Boolean).join(' · ') || '—' },
    { label: '主要诊断', value: o.primaryDisease || '—' },
    { label: '合并诊断', value: o.secondaryDisease || '—' },
    { label: '所在机构', value: o.hospitalName || '—' },
    { label: '手机号', value: o.phone || '—' },
  ]
})

async function load() {
  loading.value = true
  try {
    overview.value = await portalApi.overview()
  } catch (e) {
    toast.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

function logout() {
  clearSession()
  toast.success('已退出登录')
  router.replace('/login')
}

onMounted(load)
</script>

<template>
  <div class="me">
    <header class="profile">
      <div class="avatar">{{ (name || '·').slice(-1) }}</div>
      <div class="who">
        <h1>{{ name }}</h1>
        <p>{{ overview?.primaryDisease || '康复随访中' }}</p>
      </div>
    </header>

    <div v-if="loading" class="skeleton" style="height: 200px; border-radius: 16px" />

    <template v-else>
      <section class="card">
        <h2 class="card-title">我的档案</h2>
        <dl class="rows">
          <div v-for="r in rows" :key="r.label" class="row">
            <dt>{{ r.label }}</dt>
            <dd>{{ r.value }}</dd>
          </div>
        </dl>
      </section>

      <section class="card">
        <h2 class="card-title">我的团队</h2>
        <div class="team">
          <div class="member">
            <span class="member-ico"><AppIcon name="users" :size="17" /></span>
            <div class="member-main">
              <strong>{{ overview?.consultantName || '待分配' }}</strong>
              <em>随访顾问</em>
            </div>
            <a v-if="overview?.consultantPhone" class="member-phone" :href="`tel:${overview.consultantPhone}`">
              <AppIcon name="phone" :size="15" />
            </a>
          </div>
          <div class="member">
            <span class="member-ico"><AppIcon name="shield" :size="17" /></span>
            <div class="member-main">
              <strong>{{ overview?.doctorName || '待分配' }}</strong>
              <em>主治医生</em>
            </div>
            <a v-if="overview?.doctorPhone" class="member-phone" :href="`tel:${overview.doctorPhone}`">
              <AppIcon name="phone" :size="15" />
            </a>
          </div>
        </div>
        <p class="hint" style="margin-top: 9px">遇到眼睛剧痛、突然看不清、眼外伤等紧急情况，请立即前往眼科急诊或拨打 120</p>
      </section>

      <section class="card quiet">
        <p class="privacy">
          <AppIcon name="shield" :size="15" />
          你的打卡、自评和对话只有你和你的随访团队能看到。
        </p>
      </section>

      <button class="btn btn-ghost btn-block logout" @click="logout">
        <AppIcon name="logout" :size="15" />
        退出登录
      </button>
    </template>
  </div>
</template>

<style scoped>
.me {
  display: flex;
  flex-direction: column;
  gap: 13px;
}
.profile {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 4px 2px 6px;
}
.avatar {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: var(--primary-soft);
  color: var(--primary-ink);
  border: 1px solid var(--primary-soft-2);
  font-family: var(--font-display);
  font-size: 22px;
}
.who h1 {
  font-family: var(--font-display);
  font-size: 22px;
  letter-spacing: 0.02em;
}
.who p {
  font-size: 12.5px;
  color: var(--muted);
}

.card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  padding: 14px 15px;
  box-shadow: var(--shadow-xs);
}
.card-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
  letter-spacing: 0.06em;
  margin-bottom: 10px;
}
.rows {
  margin: 0;
  display: flex;
  flex-direction: column;
}
.row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px dashed var(--line-soft);
}
.row:last-child {
  border-bottom: 0;
}
.row dt {
  font-size: 12px;
  color: var(--muted);
  flex-shrink: 0;
}
.row dd {
  margin: 0;
  font-size: 13px;
  color: var(--ink);
  text-align: right;
  word-break: break-all;
}

.team {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.member {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  background: var(--surface-2);
  border-radius: 11px;
}
.member-ico {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  background: var(--primary-soft);
  color: var(--primary-ink);
}
.member-main {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}
.member-main strong {
  font-size: 13px;
  font-weight: 600;
}
.member-main em {
  font-style: normal;
  font-size: 11px;
  color: var(--muted-2);
}
.member-phone {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: var(--surface);
  border: 1px solid var(--line);
  color: var(--primary);
  text-decoration: none;
}

.quiet {
  background: var(--surface-3);
  border-color: var(--line-soft);
  box-shadow: none;
}
.privacy {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  font-size: 12px;
  color: var(--muted);
  line-height: 1.55;
}

.logout {
  color: var(--crisis);
  border-color: var(--crisis-line);
  background: var(--surface);
  gap: 6px;
}
.logout:hover {
  background: var(--crisis-soft);
}
</style>
