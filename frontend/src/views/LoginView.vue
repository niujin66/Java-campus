<script setup lang="ts">
import { ref } from 'vue'
import { ArrowLeft, Eye, EyeOff, Repeat2 } from 'lucide-vue-next'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { resolveLoginTarget } from '../router'
import { useAuthStore, type UserRole } from '../stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const roles: { value: UserRole; label: string }[] = [
  { value: 'student', label: '学生' },
  { value: 'club', label: '公益社团' },
  { value: 'admin', label: '管理员' },
]
const role = ref<UserRole>('student')
const username = ref('')
const password = ref('')
const remember = ref(false)
const showPassword = ref(false)
const busy = ref(false)
const error = ref('')

async function submit() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    const fallback = await auth.signIn({
      username: username.value.trim(), password: password.value, role: role.value, remember: remember.value,
    })
    await router.replace(resolveLoginTarget(router, route.query.redirect, fallback, auth.user))
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '登录失败，请重试'
  } finally {
    password.value = ''
    busy.value = false
  }
}
</script>

<template>
  <div class="login-layout">
    <aside class="login-identity">
      <RouterLink class="login-brand" to="/" aria-label="Campus Loop 首页">
        <Repeat2 :size="25" aria-hidden="true" />
        <span>Campus Loop<span class="login-brand-dot">.</span></span>
      </RouterLink>
      <div class="login-identity-copy">
        <h1>校园好物，<br />继续流转。</h1>
        <p>中南大学校园闲置互助平台</p>
      </div>
      <RouterLink class="login-back" to="/"><ArrowLeft :size="17" /> 返回闲置广场</RouterLink>
    </aside>

    <div class="login-main">
      <form class="login-form auth-form" @submit.prevent="submit">
        <h2>登录 Campus Loop</h2>
        <fieldset class="login-roles">
          <legend>选择登录身份</legend>
          <label v-for="entry in roles" :key="entry.value">
            <input v-model="role" type="radio" name="role" :value="entry.value" />
            <span>{{ entry.label }}</span>
          </label>
        </fieldset>

        <label class="auth-field" for="login-username">
          {{ role === 'student' ? '学号或账号' : '账号' }}
          <input id="login-username" v-model="username" autocomplete="username" required minlength="3"
            maxlength="30" :placeholder="role === 'student' ? '请输入账号或已认证学号' : '请输入账号'" />
        </label>

        <div class="auth-field">
          <label for="login-password">密码</label>
          <div class="password-field">
            <input id="login-password" v-model="password" :type="showPassword ? 'text' : 'password'"
              autocomplete="current-password" required minlength="6" maxlength="20" placeholder="请输入密码" />
            <button type="button" class="password-visibility" :aria-label="showPassword ? '隐藏密码' : '显示密码'"
              :aria-pressed="showPassword" @click="showPassword = !showPassword">
              <EyeOff v-if="showPassword" :size="19" /><Eye v-else :size="19" />
            </button>
          </div>
        </div>

        <label class="auth-checkbox"><input v-model="remember" type="checkbox" /> 记住会话</label>
        <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
        <button class="auth-primary" type="submit" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
        <p v-if="role === 'student'" class="auth-hint">学生登录后可在个人中心完成校园身份核对。</p>
      </form>
    </div>
  </div>
</template>
