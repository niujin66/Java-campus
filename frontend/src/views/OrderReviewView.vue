<script setup lang="ts">
import { useOrderReview } from '../lib/credit'

const props = defineProps<{ orderId: number }>()
const { order, score, content, tags, error, busy, submit } = useOrderReview(() => props.orderId)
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
