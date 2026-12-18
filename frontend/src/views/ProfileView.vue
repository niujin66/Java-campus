<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeftRight, ArrowUpRight, BadgeCheck, Boxes, ChevronLeft, ChevronRight, FileCheck2, Gift, HandHeart, Heart, Loader2, Package, PackageCheck, Plus, RefreshCw, ShieldCheck, Star, MapPin } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import ProductCard from '../components/ProductCard.vue'
import CampusAuthForm from '../components/CampusAuthForm.vue'
import { ApiError } from '../api/http'
import { fetchMyOrders, orderStatusLabel, settlementLabel, type OrderSummary } from '../api/order'
import { useAuthStore } from '../stores/auth'

const props = defineProps<{ items: Listing[]; favorites: string[] }>()
const emit = defineEmits<{ switch: [page: string]; detail: [id: string]; favorite: [id: string]; chat: [id: string]; toast: [text: string] }>()
const tab = ref('我的收藏')
const auth = useAuthStore()
const displayName = computed(() => auth.user?.realName || auth.user?.username || '校园用户')
const roleLabel = computed(() => auth.isAdmin ? '管理员' : auth.isClub ? '公益社团' : '学生')
const signingOut = ref(false)
const logoutError = ref('')

async function signOut() {
  signingOut.value = true
  logoutError.value = ''
  try {
    await auth.signOut()
    emit('switch', 'login')
  } catch (error) {
    logoutError.value = error instanceof Error ? error.message : '退出失败，请重试'
  } finally {
    signingOut.value = false
  }
}
const favoriteItems = computed(() => props.items.filter(item => props.favorites.includes(item.id)))
const myItems = computed(() => props.items.filter(item => item.seller === '我'))
const tabs: { name: string; icon: Component; page?: string }[] = [
  { name: '我的收藏', icon: Heart },
  { name: '我的发布', icon: Package },
  { name: '我的闲置', icon: PackageCheck, page: 'my-items' },
  { name: '我的流转', icon: ArrowLeftRight },
  { name: '诚信档案', icon: ShieldCheck },
  { name: '捐赠凭证', icon: Gift },
]

/* ---- 我的流转（UI 19，对接 B12 /order/my，点击跳转 08 详情）---- */
const ORDER_PAGE_SIZE = 12
const orderFilters = [
  { label: '全部', value: null },
  { label: '待确认', value: 0 },
  { label: '已确认', value: 1 },
  { label: '待面交', value: 2 },
  { label: '已完成', value: 3 },
  { label: '已取消', value: 4 },
]
const router = useRouter()
const orderStatus = ref<number | null>(null)
const orderPage = ref(1)
const orderTotal = ref(0)
const orderPages = ref(1)
const orders = ref<OrderSummary[]>([])
const ordersLoading = ref(false)
const ordersError = ref('')
const loadedOnce = ref(false)

const orderTotalPages = computed(() => Math.max(1, orderPages.value || 1))
const orderRangeText = computed(() => {
  if (!orderTotal.value) return '暂无记录'
  const start = (orderPage.value - 1) * ORDER_PAGE_SIZE + 1
  const end = Math.min(orderTotal.value, orderPage.value * ORDER_PAGE_SIZE)
  return `第 ${start}–${end} 条 / 共 ${orderTotal.value} 条`
})

function describeOrderError(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.code === 1002 || error.code === 1005) return '登录状态已失效，请重新登录后查看流转记录。'
    if (error.code === 1003) return '当前账号无权查看流转记录（仅限已认证学生）。'
    return error.message || '流转记录加载失败，请稍后重试'
  }
  return error instanceof Error ? error.message : '网络或系统繁忙，请稍后重试'
}

async function loadOrders() {
  if (ordersLoading.value) return
  ordersLoading.value = true
  ordersError.value = ''
  try {
    const data = await fetchMyOrders({
      page: orderPage.value,
      pageSize: ORDER_PAGE_SIZE,
      orderStatus: orderStatus.value ?? undefined,
    })
    orders.value = Array.isArray(data?.list) ? data.list : []
    orderTotal.value = data?.total ?? orders.value.length
    orderPages.value = Math.max(1, data?.pages ?? 1)
    loadedOnce.value = true
    if (orderPage.value > orderPages.value) {
      // 后端页数收敛（例如筛选后条数变少）：回到最后一页重新拉一次。
      orderPage.value = orderPages.value
      safeReload()
    }
  } catch (error) {
    orders.value = []
    orderTotal.value = 0
    orderPages.value = 1
    ordersError.value = describeOrderError(error)
    loadedOnce.value = true
  } finally {
    ordersLoading.value = false
  }
}

/** 延后一拍重载，避免在本次请求的 finally 之前再次进入 loadOrders。 */
function safeReload() {
  setTimeout(() => { void loadOrders() }, 0)
}

function selectOrderFilter(value: number | null) {
  if (orderStatus.value === value) return
  orderStatus.value = value
  orderPage.value = 1
  void loadOrders()
}

function turnOrderPage(delta: number) {
  const next = orderPage.value + delta
  if (next < 1 || next > orderTotalPages.value || ordersLoading.value) return
  orderPage.value = next
  void loadOrders()
}

function openOrder(orderId: number) {
  void router.push({ name: 'order-detail', params: { id: String(orderId) } }).catch(() => {
    emit('switch', 'exchange')
  })
}

function orderBadgeClass(status: number): string {
  if (status === 3) return 'done'
  if (status === 4 || status === 5) return 'closed'
  return 'active'
}

onMounted(() => {
  if (tab.value === '我的流转') void loadOrders()
})
watch(tab, (next) => {
  if (next === '我的流转' && !loadedOnce.value) void loadOrders()
})
</script>

<template>
  <div class="container-wide profile-page">
    <div class="page-breadcrumb"><span>中南大学</span><ChevronRight :size="13" /><strong>个人中心</strong></div>
    <div class="profile-hero">
      <div class="profile-identity">
        <span class="profile-avatar-large">{{ displayName.slice(0, 1) }}</span>
        <div>
          <span class="profile-role"><BadgeCheck :size="15" /> {{ roleLabel }}</span>
          <h1>{{ displayName }}</h1>
          <p><MapPin :size="15" /> 中南大学{{ auth.user?.campus ? ` · ${auth.user.campus}` : '' }}</p>
        </div>
      </div>
      <div v-if="auth.isVerifiedStudent" class="profile-hero-stats">
        <div><strong>{{ auth.user?.creditScore ?? '—' }}</strong><span>诚信积分</span></div>
        <div><strong>{{ myItems.length }}</strong><span>本地发布</span></div>
        <div><strong>{{ favorites.length }}</strong><span>收藏好物</span></div>
      </div>
    </div>
    <div class="profile-auth">
      <CampusAuthForm v-if="auth.user?.role === 'student'" />
      <section class="auth-panel" aria-labelledby="account-security-title">
        <div class="auth-panel-heading">
          <h2 id="account-security-title">账号安全</h2>
          <button class="auth-secondary" type="button" :disabled="signingOut" @click="signOut">退出登录</button>
        </div>
        <p v-if="logoutError" class="auth-error" role="alert">{{ logoutError }}</p>
      </section>
    </div>
    <div v-if="auth.isVerifiedStudent" class="profile-workspace"><aside class="profile-sidebar"><h3>个人中心</h3><button v-for="entry in tabs" :key="entry.name" :class="{ active: tab === entry.name }" @click="entry.page ? emit('switch', entry.page) : tab = entry.name"><component :is="entry.icon" :size="19" /><span>{{ entry.name }}</span><ChevronRight :size="15" /></button></aside>
      <div class="profile-content"><div class="profile-content-title"><div><h2>{{ tab }}</h2><p v-if="tab === '我的收藏'">遇见喜欢的好物，先收藏起来慢慢看</p><p v-else-if="tab === '我的发布'">管理你发布的闲置物品</p><p v-else>校园流转的每一步，都值得被认真记录</p></div><button v-if="tab === '我的发布'" class="btn-outline-blue" @click="emit('switch','my-items')">管理我的闲置</button><button v-if="tab === '我的发布'" class="btn-blue" @click="emit('switch','publish')"><Plus :size="16" /> 发布新闲置</button></div>
        <template v-if="tab === '我的收藏' || tab === '我的发布'"><div v-if="(tab === '我的收藏' ? favoriteItems : myItems).length" class="products-grid profile-products"><ProductCard v-for="item in (tab === '我的收藏' ? favoriteItems : myItems)" :key="item.id" :item="item" :favorite="favorites.includes(item.id)" @open="emit('detail', $event)" @favorite="emit('favorite', $event)" @chat="emit('chat', $event)" /></div><div v-else class="profile-empty"><span><Heart v-if="tab === '我的收藏'" :size="38" /><Package v-else :size="38" /></span><h3>{{ tab === '我的收藏' ? '还没有收藏的好物' : '你还没有发布闲置' }}</h3><p>{{ tab === '我的收藏' ? '去广场看看，有喜欢的点亮小爱心。' : '让你的闲置物品遇见需要它的同学。' }}</p><button class="btn-blue" @click="emit('switch', tab === '我的收藏' ? 'market' : 'publish')">{{ tab === '我的收藏' ? '逛逛闲置广场' : '发布第一件闲置' }} <ArrowUpRight :size="16" /></button></div></template>
        <template v-if="tab === '我的流转'">
          <div class="order-filter-bar" role="group" aria-label="流转状态筛选">
            <button
              v-for="option in orderFilters"
              :key="option.label"
              type="button"
              :class="{ active: orderStatus === option.value }"
              :aria-pressed="orderStatus === option.value"
              @click="selectOrderFilter(option.value)"
            >{{ option.label }}</button>
          </div>

          <div v-if="ordersError" class="form-error" role="alert">{{ ordersError }}</div>

          <div v-if="ordersLoading && !orders.length" class="order-list-state" role="status">
            <Loader2 :size="22" class="order-spin" /><span>正在加载流转记录…</span>
          </div>

          <div v-else-if="orders.length" class="order-list">
            <button v-for="entry in orders" :key="entry.orderId" type="button" class="order-list-row" @click="openOrder(entry.orderId)">
              <span class="order-list-icon"><HandHeart v-if="entry.settlement === 'skill'" :size="19" /><ArrowLeftRight v-else :size="19" /></span>
              <span class="order-list-main">
                <strong>{{ entry.orderNo || `流转单 #${entry.orderId}` }}</strong>
                <small>
                  {{ settlementLabel(entry.settlement) }} · 目标物品 itemId {{ entry.itemId }}
                  <template v-if="entry.offerItemId"> · 换取物 {{ entry.offerItemId }}</template>
                </small>
                <small class="order-list-meta">
                  创建于 {{ entry.createTime || '—' }} · 锁定 {{ entry.lockedItems?.length ?? 0 }} 件物品
                  <template v-if="entry.dealPrice !== null && entry.dealPrice !== undefined"> · ¥{{ entry.dealPrice }}</template>
                </small>
              </span>
              <span class="record-badge" :class="orderBadgeClass(entry.orderStatus)">{{ orderStatusLabel(entry.orderStatus) }}</span>
              <ChevronRight :size="16" class="order-list-arrow" />
            </button>
          </div>

          <div v-else-if="!ordersError" class="profile-empty">
            <span><Boxes :size="38" /></span>
            <h3>{{ orderStatus === null ? '还没有流转记录' : '该状态下暂无流转单' }}</h3>
            <p>在物品详情页点「发起换物」，或到技能大厅提出互助意向。</p>
            <button class="btn-blue" @click="emit('switch', 'market')">去闲置广场看看 <ArrowUpRight :size="16" /></button>
          </div>

          <div v-if="orders.length || orderTotal" class="order-pager">
            <span>{{ orderRangeText }}</span>
            <div class="order-pager-buttons">
              <button class="btn-outline-blue" type="button" :disabled="orderPage <= 1 || ordersLoading" @click="turnOrderPage(-1)"><ChevronLeft :size="16" /> 上一页</button>
              <strong>{{ orderPage }} / {{ orderTotalPages }}</strong>
              <button class="btn-outline-blue" type="button" :disabled="orderPage >= orderTotalPages || ordersLoading" @click="turnOrderPage(1)">下一页 <ChevronRight :size="16" /></button>
            </div>
            <button class="order-refresh" type="button" :disabled="ordersLoading" @click="loadOrders"><RefreshCw :size="15" /> 刷新</button>
          </div>
        </template>
        <template v-if="tab === '诚信档案'"><div class="credit-panel"><div class="credit-score"><small>当前诚信积分</small><strong>820 <span>/ 1000</span></strong><div class="credit-bar"><span /></div><p><ShieldCheck :size="16" /> 诚信表现良好 · 可正常发布与流转</p></div><div class="credit-rules"><h3>积分记录（示例）</h3><div><span><BadgeCheck :size="17" /> 完成一次校内交换</span><strong>+5</strong></div><div><span><Star :size="17" /> 获得一条好评</span><strong>+3</strong></div><div><span><Package :size="17" /> 发布真实物品</span><strong>+2</strong></div></div></div></template>
        <template v-if="tab === '捐赠凭证'"><div class="donation-certificate"><span class="certificate-icon"><FileCheck2 :size="33" /></span><div><small>捐赠凭证 · 示例</small><h3>旧书新知计划</h3><p>凭证编号 DN20261121004</p><p>校园公益社团已登记接收教材 2 件（演示）</p></div><button class="btn-outline-blue" @click="emit('toast', '电子凭证下载需正式版服务端生成 PDF')">查看凭证 <ChevronRight :size="16" /></button></div></template>
      </div>
    </div>
  </div>
</template>
