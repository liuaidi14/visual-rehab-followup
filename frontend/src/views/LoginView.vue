<script setup>
import { nextTick, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import { authApi } from '../lib/api'
import { saveLogin } from '../stores/session'
import { toast } from '../stores/toast'

const router = useRouter()
const route = useRoute()

const form = ref({ username: '', password: '' })
const loading = ref(false)
const error = ref('')
const passwordRef = ref(null)

const demoAccounts = [
  { username: 'ai_test', label: '随访顾问', desc: '待办与预警' },
  { username: 'region_bj', label: '区域经理', desc: '北京区域' },
  { username: 'test_doc', label: '管理员', desc: '全院视角' },
  { username: 'patient01', label: '患者', desc: '手机端' },
]

function pick(account) {
  form.value.username = account.username
  form.value.password = '123456'
  error.value = ''
  nextTick(() => passwordRef.value?.focus())
}

async function submit() {
  error.value = ''
  if (!form.value.username.trim() || !form.value.password) {
    error.value = '请输入账号和密码'
    return
  }
  loading.value = true
  try {
    const data = await authApi.login(form.value.username.trim(), form.value.password)
    saveLogin(data)
    toast.success(`欢迎回来，${data.realName || data.username}`)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const role = Number(data.role)
    // 区域经理没有工作台，落地页是区域看板
    const isRegion = role === 5
    const isStaff = [2, 3, 4, 5].includes(role)
    const fallback = isRegion ? '/dashboard' : isStaff ? '/workbench' : '/m/home'
    const allowed = isStaff || redirect.startsWith('/m') || redirect.startsWith('/assistant')
    router.replace(redirect && allowed ? redirect : fallback)
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}

/** 开发期把账号写进输入框，避免每次手敲；生产构建时这段会被 tree-shake 掉吗？不会，所以做显隐控制 */
const showDemo = import.meta.env.DEV
</script>

<template>
  <div class="login">
    <!-- 左：品牌叙述 -->
    <section class="pitch">
      <div class="pitch-bg" aria-hidden="true">
        <span class="ring ring-1" />
        <span class="ring ring-2" />
        <span class="ring ring-3" />
      </div>

      <header class="pitch-brand">
        <span class="mark">
          <AppIcon name="leaf" :size="20" :stroke-width="1.9" />
        </span>
        <span class="mark-text">心屿 · 康复随访</span>
      </header>

      <div class="pitch-body">
        <h1>让每一次随访<br />都接得住人。</h1>
        <p>
          精神科康复随访的多院协作平台。患者档案、随访计划、风险预警与 AI
          对话，收在同一个工作台里。
        </p>

        <div class="pitch-stats">
          <div class="stat">
            <strong>100<span>+</span></strong>
            <span>协作医院</span>
          </div>
          <div class="stat">
            <strong>2.0<span>万</span></strong>
            <span>在管患者</span>
          </div>
          <div class="stat">
            <strong>24<span>h</span></strong>
            <span>风险监测</span>
          </div>
        </div>
      </div>

      <footer class="pitch-foot">
        <span class="dot" />
        数据按角色隔离 · 操作全程留痕
      </footer>
    </section>

    <!-- 右：登录表单 -->
    <section class="form-side">
      <div class="form-box">
        <div class="form-head">
          <h2>登录工作台</h2>
          <p>使用医院分配的账号登录，账号状态与角色由管理员维护</p>
        </div>

        <form @submit.prevent="submit">
          <div class="field">
            <label class="label" for="username">账号 / 手机号</label>
            <input
              id="username"
              v-model="form.username"
              class="input"
              autocomplete="username"
              placeholder="请输入账号"
              @input="error = ''"
            />
          </div>

          <div class="field">
            <label class="label" for="password">密码</label>
            <input
              id="password"
              ref="passwordRef"
              v-model="form.password"
              class="input"
              type="password"
              autocomplete="current-password"
              placeholder="请输入密码"
              @input="error = ''"
            />
          </div>

          <Transition name="fade">
            <p v-if="error" class="form-error">
              <AppIcon name="alert" :size="14" />
              {{ error }}
            </p>
          </Transition>

          <button class="btn btn-primary btn-block login-btn" type="submit" :disabled="loading">
            <AppIcon v-if="loading" name="refresh" :size="16" class="spin" />
            {{ loading ? '正在登录' : '登 录' }}
          </button>
        </form>

        <div v-if="showDemo" class="demo">
          <div class="demo-title">测试账号（点击填入）</div>
          <div class="demo-list">
            <button
              v-for="account in demoAccounts"
              :key="account.username"
              class="demo-chip"
              type="button"
              @click="pick(account)"
            >
              <span class="demo-name">{{ account.username }}</span>
              <span class="demo-role">{{ account.label }}</span>
            </button>
          </div>
          <p class="hint">统一密码 123456 · 仅开发环境显示</p>
        </div>

        <p class="legal">
          登录即表示你已知悉患者隐私保护要求，不得将对话与档案内容用于随访以外用途。
        </p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  min-height: 100vh;
  background: var(--surface);
}

/* ---------- 左侧 ---------- */
.pitch {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 38px 46px 34px;
  background: linear-gradient(155deg, #0c4f49 0%, #0a3f3b 55%, #072e2b 100%);
  color: #eaf4f1;
  overflow: hidden;
}

.pitch-bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
}
.ring {
  position: absolute;
  border-radius: 50%;
  border: 1px solid rgba(214, 240, 234, 0.14);
}
.ring-1 {
  width: 560px;
  height: 560px;
  right: -220px;
  top: -180px;
}
.ring-2 {
  width: 380px;
  height: 380px;
  right: -120px;
  bottom: -140px;
  border-color: rgba(214, 240, 234, 0.1);
}
.ring-3 {
  width: 760px;
  height: 760px;
  left: -340px;
  bottom: -520px;
  border-color: rgba(214, 240, 234, 0.08);
}

.pitch-brand {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  letter-spacing: 0.08em;
  color: #c9e5de;
}
.mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: rgba(234, 244, 241, 0.12);
  border: 1px solid rgba(234, 244, 241, 0.2);
  color: #d8efe9;
}

.pitch-body {
  position: relative;
  max-width: 440px;
}
.pitch-body h1 {
  font-family: var(--font-display);
  font-size: clamp(34px, 3.6vw, 46px);
  font-weight: 600;
  line-height: 1.32;
  letter-spacing: 0.02em;
  margin-bottom: 20px;
}
.pitch-body > p {
  font-size: 13.5px;
  line-height: 1.9;
  color: rgba(226, 242, 238, 0.72);
  max-width: 380px;
}

.pitch-stats {
  display: flex;
  gap: 40px;
  margin-top: 40px;
}
.stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.stat strong {
  font-family: var(--font-display);
  font-size: 26px;
  font-weight: 600;
  letter-spacing: 0.01em;
}
.stat strong span {
  font-size: 14px;
  margin-left: 2px;
  color: #9dcfc5;
}
.stat > span {
  font-size: 11.5px;
  color: rgba(226, 242, 238, 0.55);
  letter-spacing: 0.06em;
}

.pitch-foot {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  color: rgba(226, 242, 238, 0.45);
  letter-spacing: 0.04em;
}
.pitch-foot .dot {
  background: #4fbfa6;
}

/* ---------- 右侧 ---------- */
.form-side {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
}
.form-box {
  width: 100%;
  max-width: 356px;
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.form-head h2 {
  font-family: var(--font-display);
  font-size: 26px;
  font-weight: 600;
  letter-spacing: 0.02em;
  margin-bottom: 6px;
}
.form-head p {
  font-size: 12.5px;
  color: var(--muted);
  line-height: 1.7;
}

form {
  display: flex;
  flex-direction: column;
  gap: 15px;
}

.form-error {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--crisis);
  background: var(--crisis-soft);
  border: 1px solid var(--crisis-line);
  padding: 8px 10px;
  border-radius: 8px;
}

.login-btn {
  height: 42px;
  margin-top: 4px;
  font-size: 14px;
  letter-spacing: 0.12em;
}

.demo {
  padding-top: 18px;
  border-top: 1px dashed var(--line);
}
.demo-title {
  font-size: 11.5px;
  color: var(--muted-2);
  margin-bottom: 9px;
  letter-spacing: 0.04em;
}
.demo-list {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}
.demo-chip {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 1px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface-2);
  transition: border-color 0.15s ease, background 0.15s ease;
}
.demo-chip:hover {
  border-color: var(--primary);
  background: var(--primary-soft);
}
.demo-name {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--ink-2);
}
.demo-role {
  font-size: 10.5px;
  color: var(--muted-2);
}

.legal {
  font-size: 11px;
  color: var(--muted-2);
  line-height: 1.7;
  padding-top: 6px;
}

@media (max-width: 900px) {
  .login {
    grid-template-columns: 1fr;
  }
  .pitch {
    padding: 26px 24px 30px;
    gap: 26px;
  }
  .pitch-body h1 {
    font-size: 30px;
  }
  .pitch-stats {
    margin-top: 24px;
    gap: 28px;
  }
  .pitch-foot {
    display: none;
  }
  .form-side {
    padding: 28px 22px 44px;
  }
}
</style>
