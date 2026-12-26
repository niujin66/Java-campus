<script setup lang="ts">
import { ref, watch } from 'vue'
import { getReviewEligibility, submitReview, type ReviewEligibility } from '../api/creditModeration'

const props = defineProps<{ orderId: number }>()
const order = ref<ReviewEligibility>()
const score = ref(5)
const content = ref('')
const tags = ref('')
const error = ref('')
const busy = ref(false)
let revision = 0

watch(() => props.orderId, async id => {
  const current = ++revision
  order.value = undefined
  score.value = 5
  content.value = ''
  tags.value = ''
  error.value = ''
  busy.value = true
  try {
    const details = await getReviewEligibility(id)
    if (current === revision) order.value = details
  } catch (failure) {
    if (current === revision) error.value = (failure as Error).message
  } finally {
    if (current === revision) busy.value = false
  }
}, { immediate: true })

async function submit() {
  if (busy.value || !order.value?.canReview) return
  const current = revision
  const labels = tags.value.split(/[,，、]/).map(tag => tag.trim()).filter(Boolean)
  if (labels.length > 10 || labels.some(tag => tag.length > 24)) {
    error.value = '最多填写 10 个标签，每个标签最多 24 个字符。'
    return
  }
  busy.value = true
  error.value = ''
  try {
    const saved = await submitReview(order.value.orderId, score.value, content.value, labels)
    if (current === revision && order.value) {
      order.value = { ...order.value, reviewId: saved.reviewId, canReview: false }
    }
  } catch (failure) {
    if (current === revision) error.value = (failure as Error).message
  } finally {
    if (current === revision) busy.value = false
  }
}
</script>

<template>
  <div class="container-wide identity-review governance">
    <section class="auth-panel">
      <div class="auth-panel-heading"><h1>流转单评价</h1><RouterLink class="auth-secondary" to="/orders">返回流转</RouterLink></div>
      <p v-if="busy && !order" role="status">正在读取流转单…</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <template v-if="order">
        <p>流转单 {{ order.orderNo }}</p>
        <p v-if="order.reviewId" role="status">评价已提交。</p>
        <p v-else-if="order.orderStatus !== 3">双方完成流转后可以评价。</p>
        <p v-else-if="!order.canReview">此流转单已超过评价期限。</p>
        <p v-if="order.canReview && order.deadline">评价截止 {{ order.deadline }}</p>
        <form v-if="order.canReview" class="governance-form" @submit.prevent="submit">
          <label for="review-score">评分</label>
          <select id="review-score" v-model="score"><option v-for="n in 5" :key="n" :value="n">{{ n }} 星</option></select>
          <label for="review-content">评价内容</label>
          <textarea id="review-content" v-model="content" rows="3" maxlength="500" />
          <label for="review-tags">标签（用逗号分隔）</label>
          <input id="review-tags" v-model="tags" maxlength="249" />
          <div><button type="submit" class="auth-primary" :disabled="busy">提交评价</button></div>
        </form>
      </template>
    </section>
  </div>
</template>
