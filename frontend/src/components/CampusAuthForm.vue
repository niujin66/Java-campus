<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { sendCampusCode, verifyCampusCode } from '../api/auth'
import { resolveLoginTarget } from '../router'
import { useAuthStore } from '../stores/auth'
import { useCampusCodeCooldown } from './useCampusCodeCooldown'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const studentNo = ref('')
const campusEmail = ref('')
const code = ref('')
const { seconds, checking, sent, refresh: refreshCooldown } = useCampusCodeCooldown(
  () => auth.user?.role === 'student' && !auth.user.authPending && !auth.isVerifiedStudent,
)
const busy = ref(false)
const error = ref('')
const feedback = ref('')

const status = computed(() => {
  if (auth.user?.authStatus === 1) return '已通过'
  if (auth.user?.authPending) return '待人工复核'
  if (auth.user?.authStatus === 2) return '未通过'
  return '未认证'
})

function identity() {
  const number = studentNo.value.trim()
  const email = campusEmail.value.trim()
  if (!/^[0-9]{3,20}$/.test(number) || !/^[^\s@]+@csu\.edu\.cn$/i.test(email)) {
    throw new Error('请填写有效学号与 @csu.edu.cn 校园邮箱')
  }
  return { studentNo: number, campusEmail: email }
}

async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  feedback.value = ''
  try {
    await action()
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '操作失败，请重试'
  } finally {
    busy.value = false
  }
}

function send() {
  if (checking.value || seconds.value) return
  void run(async () => {
    const recipient = identity()
    const result = await sendCampusCode(recipient).catch(failure => {
      void refreshCooldown()
      throw failure
    })
    sent()
    feedback.value = `验证码已发送，有效期 ${Math.floor(result.expiresIn / 60)} 分钟。`
  })
}

function submit() {
  void run(async () => {
    const applicantId = auth.user?.userId
    const result = await verifyCampusCode(identity(), code.value)
    if (!auth.user || auth.user.userId !== applicantId) return
    auth.setSession({ ...auth.user, ...result })
    code.value = ''
    feedback.value = '校园邮箱已核验，申请已提交。'
  })
}

function refresh() {
  void run(async () => {
    await auth.restoreSession(true)
    if (!auth.user) {
      await router.replace({ name: 'login', query: { redirect: route.fullPath } })
      return
    }
    if (auth.isVerifiedStudent && typeof route.query.redirect === 'string') {
      await router.replace(resolveLoginTarget(router, route.query.redirect, '/', auth.user))
    }
  })
}

</script>

<template>
  <section class="auth-panel" aria-labelledby="campus-auth-title">
    <div class="auth-panel-heading">
      <h2 id="campus-auth-title">校园身份核对</h2>
      <span class="auth-status" :data-status="status">{{ status }}</span>
    </div>
    <p v-if="auth.user?.authPending" class="auth-hint">邮箱已验证，等待管理员核对学号与校园邮箱。</p>
    <p v-else-if="auth.isVerifiedStudent" class="auth-hint">已完成校园身份核对。</p>
    <form v-else class="auth-form" @submit.prevent="submit">
      <p v-if="route.query.verify === '1'" class="auth-hint">完成校园身份核对后即可继续刚才的操作。</p>
      <label class="auth-field">学号
        <input v-model="studentNo" inputmode="numeric" autocomplete="off" required maxlength="20" pattern="[0-9]{3,20}" />
      </label>
      <label class="auth-field">校园邮箱
        <input v-model="campusEmail" type="email" autocomplete="email" required maxlength="100" placeholder="账号@csu.edu.cn" />
      </label>
      <div class="auth-inline">
        <label class="auth-field">验证码
          <input v-model.trim="code" inputmode="numeric" autocomplete="one-time-code" required maxlength="6" pattern="[0-9]{6}" />
        </label>
        <button class="auth-secondary" type="button" :disabled="busy || checking || seconds > 0" @click="send">
          {{ seconds > 0 ? `${seconds} 秒后重发` : '发送验证码' }}
        </button>
      </div>
      <button class="auth-primary" type="submit" :disabled="busy">提交人工复核</button>
    </form>
    <button v-if="auth.user?.authPending || auth.isVerifiedStudent" type="button" class="auth-secondary"
      :disabled="busy" @click="refresh">刷新认证状态</button>
    <p v-if="feedback" class="auth-hint" role="status">{{ feedback }}</p>
    <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
  </section>
</template>
