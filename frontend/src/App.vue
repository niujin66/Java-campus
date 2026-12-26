<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter, type RouteLocationRaw } from 'vue-router'
import { CheckCircle2, X, Bell, ArrowUpRight, HeartHandshake, ShieldCheck, BadgeCheck } from 'lucide-vue-next'
import SiteHeader from './components/SiteHeader.vue'
import MessagesView from './views/MessagesView.vue'
import MarketplaceView from './views/MarketplaceView.vue'
import SearchView from './views/SearchView.vue'
import ProductDetailView from './views/ProductDetailView.vue'
import PublishView from './views/PublishView.vue'
import MyItemsView from './views/MyItemsView.vue'
import OrderCreateView from './views/OrderCreateView.vue'
import OrderDetailView from './views/OrderDetailView.vue'
import OrderAppointView from './views/OrderAppointView.vue'
import SkillHallView from './views/SkillHallView.vue'
import SkillDetailView from './views/SkillDetailView.vue'
import DonationApplyView from './views/DonationApplyView.vue'
import ClubDonationView from './views/ClubDonationView.vue'
import DonationCertView from './views/DonationCertView.vue'
import CommunityView from './views/CommunityView.vue'
import ProfileView from './views/ProfileView.vue'
import CreditArchiveView from './views/CreditArchiveView.vue'
import LoginView from './views/LoginView.vue'
import AdminAuditView from './views/AdminAuditView.vue'
import { listings, type Listing } from './data/items'
import { fetchNotifies, fetchUnreadCount, markAllNotifiesRead, type NotifyItem } from './api/notify'
import { formatMessageTime, notifyTypeLabel, previewText } from './lib/messages'
import { useAuthStore } from './stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
/** 看板依赖 ECharts，按需加载，避免非管理端页面为图表库付出首屏体积。 */
const AdminStatsView = defineAsyncComponent(() => import('./views/AdminStatsView.vue'))
const pages: Record<string, string> = {
  search: 'search',
  'item-detail': 'detail', 'my-items': 'my-items', 'order-create': 'order-create-view',
  'order-detail': 'order-detail-view', 'order-appoint': 'order-appoint-view', orders: 'exchange',
  'skill-hall': 'skill-hall', 'skill-detail': 'skill-detail', 'donation-apply': 'donation-apply',
  'donation-cert': 'donation-cert', 'club-donation': 'club', 'credit-archive': 'credit',
  'admin-stats': 'admin', 'admin-audit': 'admin-audit', activities: 'events',
  login: 'login', publish: 'publish', profile: 'profile', messages: 'messages',
  urgent: 'urgent', donate: 'donation-apply',
}
const destinations: Record<string, RouteLocationRaw> = {
  market: '/', login: '/login', publish: '/publish', profile: '/profile', credit: '/credit', messages: '/messages',
  'my-items': '/my-items',
  skills: '/skills', donate: '/donate', urgent: '/urgent', events: '/activities', exchange: '/orders',
  admin: '/admin/stats', 'admin-audit': '/admin/audit', club: '/club/donation',
}
const page = computed(() => pages[String(route.name)] ?? 'market')
const headerActive = computed(() => {
  if (page.value === 'skill-hall' || page.value === 'skill-detail') return 'skills'
  if (page.value === 'donation-apply' || page.value === 'donation-cert') return 'donate'
  return page.value
})
const allItems = ref<Listing[]>([...listings])
const search = ref('')
const activeItemId = computed(() => String(route.params.id ?? route.params.itemId ?? ''))
const favorites = ref<string[]>([])
const messageTargetId = ref<string | null>(null)
const notificationsOpen = ref(false)
const toast = ref('')
/**
 * B34 未读数：真实取自 /api/notify/unreadCount。
 * 口径：只统计站内通知（notify）；trade_message 没有已读列，会话未读状态无法持久化，
 * 因此这里的角标不会、也不应该包含"未读会话消息"。
 */
const unreadCount = ref(0)
const popoverNotifies = ref<NotifyItem[]>([])
const popoverLoading = ref(false)
let toastTimer: ReturnType<typeof setTimeout> | null = null

const activeItem = computed(() => allItems.value.find(item => item.id === activeItemId.value) ?? null)

watch(() => auth.user?.userId, () => {
  allItems.value = [...listings]
  favorites.value = []
  messageTargetId.value = null
  notificationsOpen.value = false
  popoverNotifies.value = []
  void refreshUnreadCount()
}, { immediate: true })

async function refreshUnreadCount() {
  if (!auth.isVerifiedStudent) {
    unreadCount.value = 0
    return
  }
  try {
    const result = await fetchUnreadCount()
    unreadCount.value = Number(result.unreadCount ?? 0)
  } catch {
    // 未读完数拿不到不该干扰主界面：降级为 0（刷新或进入消息中心会再取一次）
    unreadCount.value = 0
  }
}

async function loadPopoverNotifies() {
  if (!auth.isVerifiedStudent) {
    popoverNotifies.value = []
    return
  }
  popoverLoading.value = true
  try {
    const page = await fetchNotifies({ page: 1, pageSize: 5 })
    popoverNotifies.value = page.list
  } catch {
    popoverNotifies.value = []
  } finally {
    popoverLoading.value = false
  }
}

function toggleNotifications() {
  notificationsOpen.value = !notificationsOpen.value
  if (notificationsOpen.value) {
    void loadPopoverNotifies()
    void refreshUnreadCount()
  }
}

async function readAllFromPopover() {
  try {
    const result = await markAllNotifiesRead()
    popoverNotifies.value = popoverNotifies.value.map(item => ({ ...item, isRead: 1 }))
    unreadCount.value = 0
    showToast(`已将 ${result.updated} 条通知标为已读`)
  } catch {
    showToast('全部已读失败，请稍后重试')
  }
}

function navigate(next: string) {
  notificationsOpen.value = false
  void router.push(destinations[next] ?? '/')
}

function openDetail(id: string) {
  void router.push({ name: 'item-detail', params: { id } })
}

function openChat(id?: string) {
  messageTargetId.value = id ?? null
  navigate('messages')
}

function openExchange(id: string) {
  void router.push({ name: 'order-create', params: { itemId: id } })
}

function openOrder(orderId: number) {
  void router.push({ name: 'order-detail', params: { id: String(orderId) } })
}

function backFromAppoint() {
  const id = Number(route.params.id)
  if (Number.isSafeInteger(id) && id > 0) {
    openOrder(id)
  } else {
    navigate('profile')
  }
}

function toggleFavorite(id: string) {
  if (!auth.isVerifiedStudent) {
    if (auth.isAdmin || auth.isClub) {
      showToast('收藏功能面向已认证学生')
    } else {
      navigate('profile')
    }
    return
  }
  if (favorites.value.includes(id)) {
    favorites.value = favorites.value.filter(x => x !== id)
    showToast('已取消收藏')
  } else {
    favorites.value = [...favorites.value, id]
    showToast('已加入我的收藏')
  }
}

function showToast(message: string) {
  toast.value = message
  if (toastTimer) clearTimeout(toastTimer)
  toastTimer = setTimeout(() => { toast.value = '' }, 3400)
}

/**
 * B03 发布成功后的收尾：真实落库的物品是「待审核」状态，广场暂时看不到，
 * 所以直接带用户去「我的闲置」查看，而不是伪造一张本地卡片塞进广场列表。
 */
function onPublished(count: number) {
  navigate('my-items')
  showToast(`已提交 ${count} 件闲置，审核通过后会在闲置广场展示`)
}

/** 「我的闲置」发出的数字 id 转成详情页需要的字符串 id。 */
function openMyItem(id: number) {
  openDetail(String(id))
}

/** 锁定中的物品直达对应业务单：order → 流转单详情，donation → 快捐通道。 */
function openLockedOrder(payload: { kind: string; refId: number | null }) {
  if (payload.kind === 'order' && payload.refId != null) {
    void router.push({ name: 'order-detail', params: { id: payload.refId } })
    return
  }
  if (payload.kind === 'donation') {
    navigate('donate')
    return
  }
  showToast('该物品已被流转单占用，可在流转记录中查看')
}

function searchAll(value: string) {
  search.value = value
  if (page.value !== 'market') navigate('market')
}

onBeforeUnmount(() => { if (toastTimer) clearTimeout(toastTimer) })
</script>

<template>
  <SiteHeader v-if="page !== 'login'" :active="headerActive" :search-value="search" :favorite-count="favorites.length" :unread-count="unreadCount" @navigate="navigate" @search="searchAll" @chat="openChat()" @notifications="toggleNotifications" />
  <main id="main-content" class="page-root" :class="{ 'page-root-messages': page === 'messages' }">
    <LoginView v-if="page === 'login'" />
    <MarketplaceView v-else-if="page === 'market'" :items="allItems" :favorites="favorites" :search="search" @open="openDetail" @favorite="toggleFavorite" @chat="openChat" @publish="navigate('publish')" @switch="navigate" @clear-search="search = ''" />
    <SearchView v-else-if="page === 'search'" />
    <ProductDetailView v-else-if="page === 'detail'" :item-id="activeItemId" :fallback="activeItem" :favorite="favorites.includes(activeItemId)" @back="navigate('market')" @favorite="toggleFavorite" @chat="openChat" @exchange="openExchange" />
    <PublishView v-else-if="page === 'publish'" @back="navigate('market')" @published="onPublished" />
    <MyItemsView v-else-if="page === 'my-items'" @back="navigate('market')" @detail="openMyItem" @order="openLockedOrder" @toast="showToast" />
    <OrderCreateView v-else-if="page === 'order-create-view'" :item-id="activeItemId || String(route.params.itemId ?? '')" :item-title="activeItem?.title" :item-price="activeItem?.price ?? null" :item-campus="activeItem?.campus" :item-seller="activeItem?.seller" @back="navigate('market')" @created="openOrder" @toast="showToast" />
    <OrderDetailView v-else-if="page === 'order-detail-view'" :order-id="String(route.params.id ?? '')" @back="navigate('profile')" @toast="showToast" />
    <OrderAppointView v-else-if="page === 'order-appoint-view'" :order-id="String(route.params.id ?? '')" @back="backFromAppoint" @toast="showToast" />
    <ProfileView v-else-if="page === 'profile'" />
    <CreditArchiveView v-else-if="page === 'credit'" />
    <MessagesView v-else-if="page === 'messages'" :items="allItems" :initial-item-id="messageTargetId" @back="navigate('market')" @detail="openDetail" @toast="showToast" @unread="unreadCount = $event" @open-order="openOrder" />
    <Suspense v-else-if="page === 'admin' && auth.isAdmin">
      <AdminStatsView @toast="showToast" />
      <template #fallback><div class="stats-view-loading">正在加载统计看板…</div></template>
    </Suspense>
    <AdminAuditView v-else-if="page === 'admin-audit' && auth.isAdmin" />
    <SkillHallView v-else-if="page === 'skill-hall'" @back="navigate('market')" @toast="showToast" />
    <SkillDetailView v-else-if="page === 'skill-detail'" :skill-id="String(route.params.id ?? '')" @back="navigate('skills')" @toast="showToast" />
    <DonationApplyView v-else-if="page === 'donation-apply'" :item-id="String(route.params.itemId ?? '')" @back="navigate('market')" @toast="showToast" />
    <DonationCertView v-else-if="page === 'donation-cert'" :donation-id="String(route.params.id ?? '')" @back="navigate('donate')" />
    <ClubDonationView v-else-if="page === 'club' && (auth.isClub || auth.isAdmin)" @toast="showToast" />
    <CommunityView v-else :kind="page" :items="allItems" :favorites="favorites" @switch="navigate" @detail="openDetail" @favorite="toggleFavorite" @chat="openChat" @toast="showToast" />
  </main>

  <footer v-if="page !== 'messages' && page !== 'login'" class="site-footer"><div class="container-wide footer-layout"><div class="footer-brand"><span class="footer-mark"><HeartHandshake :size="23" /></span><span><strong>Campus Loop</strong><small>中南大学校园闲置互助平台</small></span></div><div class="footer-links"><button @click="navigate('market')">闲置广场</button><button @click="navigate('skills')">技能互助</button><button @click="navigate('donate')">公益快捐</button><button @click="navigate('profile')">{{ auth.isLoggedIn ? '个人中心' : '登录' }}</button></div><div class="footer-sign"><ShieldCheck :size="15" /> 中南大学课程项目 UI 演示 · 非学校官方平台</div></div></footer>

  <div v-if="notificationsOpen" class="notification-popover">
    <div class="notification-head"><strong><Bell :size="18" /> 消息通知</strong><button @click="notificationsOpen = false" aria-label="关闭通知"><X :size="17" /></button></div>
    <p v-if="!auth.isVerifiedStudent" class="notification-empty">通知面向已认证学生：完成校园认证后即可收到流转单、审核与诚信积分通知。</p>
    <p v-else-if="popoverLoading" class="notification-empty">正在加载通知…</p>
    <p v-else-if="!popoverNotifies.length" class="notification-empty">暂时没有通知。</p>
    <template v-else>
      <button v-for="notify in popoverNotifies" :key="notify.notifyId" type="button" class="notification-item" @click="notificationsOpen = false; navigate('messages')">
        <span><BadgeCheck :size="18" /></span>
        <div><strong>{{ notify.title }}</strong><p>{{ previewText(notify.content, 60) }}</p><small>{{ notifyTypeLabel(notify.notifyType) }} · {{ formatMessageTime(notify.createTime) }} · {{ notify.isRead === 0 ? '未读' : '已读' }}</small></div>
      </button>
    </template>
    <button class="notification-all" @click="readAllFromPopover"><Bell :size="16" /> 全部标为已读（{{ unreadCount }}）</button>
    <button class="notification-all" @click="notificationsOpen = false; navigate('messages')">进入消息中心 <ArrowUpRight :size="16" /></button>
  </div>
  <Transition name="toast"><div v-if="toast" class="toast-message" role="status"><CheckCircle2 :size="19" /> {{ toast }} <button aria-label="关闭提示" @click="toast = ''"><X :size="15" /></button></div></Transition>
</template>

<style scoped>
.stats-view-loading { padding: 64px 0; text-align: center; color: var(--ink-muted); font-size: 13px; }
</style>
