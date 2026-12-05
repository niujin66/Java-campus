<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  appealCredit, creditReasons, getCreditLedger, getPublicationPolicy, getReviews,
  type CreditEntry, type Page, type PublicationPolicy, type ReviewView,
} from '../api/creditModeration'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const canAppeal = computed(() => auth.user?.role !== 'student' || auth.isVerifiedStudent)
const policy = ref<PublicationPolicy>()
const ledger = ref<Page<CreditEntry>>()
const reviews = ref<Page<ReviewView>>()
const filter = ref('')
const busy = ref(false)
const error = ref('')
const message = ref('')
const active = ref<number>()
const reason = ref('')
const appealStatuses = ['待复核', '申诉通过', '申诉驳回']

async function load(page = 1) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  active.value = undefined
  try {
    const [currentPolicy, currentLedger] = await Promise.all([getPublicationPolicy(), getCreditLedger(page, filter.value)])
    policy.value = currentPolicy
    ledger.value = currentLedger
  } catch (failure) {
    ledger.value = undefined
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}

async function showReviews(page = 1) {
  if (!auth.user) return
  try {
    reviews.value = await getReviews(auth.user.userId, page)
  } catch (failure) {
    error.value = (failure as Error).message
  }
}

async function appeal(id: number) {
  if (busy.value || !reason.value.trim()) return
  busy.value = true
  error.value = ''
  try {
    const response = await appealCredit(id, reason.value.trim())
    reason.value = ''
    busy.value = false
    await load(ledger.value?.page)
    message.value = `申诉 #${response.reportId} 已提交。`
  } catch (failure) {
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <div class="container-wide identity-review governance">
    <section class="auth-panel">
      <div class="auth-panel-heading"><h1>诚信积分档案</h1><button type="button" class="auth-secondary" :disabled="busy" @click="load(ledger?.page)">刷新</button></div>
      <p v-if="policy">
        <strong>{{ policy.creditScore }} 分</strong>
        <span v-if="policy.restrictedByAdmin"> · 管理员已限制发布</span>
        <span v-else-if="policy.creditScore < 60"> · 积分低于 60 分，限制发布</span>
        <span v-if="policy.observation"> · 观察期</span>
      </p>
      <form class="auth-inline" @submit.prevent="load()">
        <label for="credit-reason">变动原因</label>
        <select id="credit-reason" v-model="filter" :disabled="busy"><option value="">全部原因</option><option v-for="(label, type) in creditReasons" :key="type" :value="type">{{ label }}</option></select>
        <button type="submit" class="auth-secondary" :disabled="busy">筛选</button>
      </form>
      <p v-if="busy" role="status">正在处理…</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="message" role="status">{{ message }}</p>
      <p v-if="ledger && !ledger.list.length">该筛选条件下暂无积分流水。</p>
      <ul v-if="ledger?.list.length" class="governance-list">
        <li v-for="row in ledger.list" :key="row.creditLogId">
          <div class="auth-panel-heading">
            <div>
              <strong>{{ creditReasons[row.reasonType ?? ''] ?? row.reasonType ?? '积分变动' }}</strong>
              <p><span v-if="row.createTime">{{ row.createTime.replace('T', ' ') }} · </span>流水 #{{ row.creditLogId }}<span v-if="row.refId"> · {{ row.reasonType === 'appeal_refund' ? '原流水' : '业务' }} #{{ row.refId }}</span></p>
              <p v-if="row.remark">{{ row.remark }}</p>
            </div>
            <strong>{{ row.changeValue > 0 ? '+' : '' }}{{ row.changeValue }} 分</strong>
          </div>
          <p v-if="row.appealStatus !== null">申诉状态：{{ appealStatuses[row.appealStatus] }}</p>
          <button v-else-if="canAppeal && row.changeValue < 0 && active !== row.creditLogId" type="button" class="auth-secondary"
                  :disabled="busy" @click="active = row.creditLogId; reason = ''; message = ''">申诉流水 #{{ row.creditLogId }}</button>
          <RouterLink v-else-if="!canAppeal && row.changeValue < 0" to="/profile?verify=1">完成校园身份核对后可申诉</RouterLink>
          <form v-if="active === row.creditLogId" class="governance-form" @submit.prevent="appeal(row.creditLogId)">
            <label :for="'appeal-' + row.creditLogId">申诉理由</label>
            <textarea :id="'appeal-' + row.creditLogId" v-model="reason" required maxlength="500" rows="3" />
            <div class="auth-inline"><button class="auth-primary" :disabled="busy || !reason.trim()">提交申诉</button><button class="auth-secondary" type="button" :disabled="busy" @click="active = undefined">取消</button></div>
          </form>
        </li>
      </ul>
      <nav v-if="ledger && ledger.pages > 1" class="auth-inline" aria-label="积分流水分页">
        <button class="auth-secondary" :disabled="busy || ledger.page <= 1" @click="load(ledger.page - 1)">上一页</button>
        <span>{{ ledger.page }} / {{ ledger.pages }}</span>
        <button class="auth-secondary" :disabled="busy || ledger.page >= ledger.pages" @click="load(ledger.page + 1)">下一页</button>
      </nav>
    </section>
    <section class="auth-panel">
      <div class="auth-panel-heading"><h2>收到的履约评价</h2><button class="auth-secondary" type="button" @click="showReviews()">查看评价</button></div>
      <p v-if="reviews && !reviews.list.length">暂无评价。</p>
      <ul v-if="reviews?.list.length" class="governance-list">
        <li v-for="review in reviews.list" :key="review.reviewId">
          <strong>{{ review.score }} / 5 · {{ review.reviewerName }}</strong>
          <p v-if="review.tags.length">{{ review.tags.join('、') }}</p><p v-if="review.content">{{ review.content }}</p><small>{{ review.createTime }}</small>
        </li>
      </ul>
      <nav v-if="reviews && reviews.pages > 1" class="auth-inline" aria-label="评价分页">
        <button class="auth-secondary" :disabled="reviews.page <= 1" @click="showReviews(reviews.page - 1)">上一页</button>
        <span>{{ reviews.page }} / {{ reviews.pages }}</span>
        <button class="auth-secondary" :disabled="reviews.page >= reviews.pages" @click="showReviews(reviews.page + 1)">下一页</button>
      </nav>
    </section>
  </div>
</template>

<style src="./governance.css"></style>
