<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getCompletedOrders, type CompletedOrder, type Page } from '../api/creditModeration'

const orders = ref<Page<CompletedOrder>>()
const busy = ref(false)
const error = ref('')

async function load(page = 1) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    orders.value = await getCompletedOrders(page)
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
      <div class="auth-panel-heading">
        <h1>已完成流转</h1>
        <button class="auth-secondary" type="button" :disabled="busy" @click="load(orders?.page)">刷新</button>
      </div>
      <p v-if="busy" role="status">正在读取已完成流转单…</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="orders && !orders.list.length">暂无已完成的流转单。</p>
      <ul v-if="orders?.list.length" class="governance-list">
        <li v-for="order in orders.list" :key="order.orderId">
          <div class="auth-panel-heading">
            <div>
              <strong>{{ order.orderNo }}</strong>
              <p>完成于 {{ order.finishTime.replace('T', ' ') }} · {{ order.reviewId ? '已评价' : order.canReview ? '待评价' : '评价已截止' }}</p>
            </div>
            <RouterLink class="auth-secondary" :to="{ name: 'order-detail', params: { id: order.orderId } }">
              {{ order.canReview ? '评价' : '查看' }} {{ order.orderNo }}
            </RouterLink>
          </div>
        </li>
      </ul>
      <nav v-if="orders && orders.pages > 1" class="auth-inline" aria-label="已完成流转分页">
        <button class="auth-secondary" :disabled="busy || orders.page <= 1" @click="load(orders.page - 1)">上一页</button>
        <span>{{ orders.page }} / {{ orders.pages }}</span>
        <button class="auth-secondary" :disabled="busy || orders.page >= orders.pages" @click="load(orders.page + 1)">下一页</button>
      </nav>
    </section>
  </div>
</template>
