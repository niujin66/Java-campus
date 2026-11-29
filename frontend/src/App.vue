<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { CheckCircle2, X, Bell, ArrowUpRight, HeartHandshake, ShieldCheck, BadgeCheck } from 'lucide-vue-next'
import SiteHeader from './components/SiteHeader.vue'
import MessagesView from './views/MessagesView.vue'
import MarketplaceView from './views/MarketplaceView.vue'
import ProductDetailView from './views/ProductDetailView.vue'
import PublishView from './views/PublishView.vue'
import CommunityView from './views/CommunityView.vue'
import ProfileView from './views/ProfileView.vue'
import { listings, type Listing } from './data/items'

const page = ref('market')
const allItems = ref<Listing[]>([...listings])
const search = ref('')
const activeItemId = ref('ipad')
const favorites = ref<string[]>(['book', 'lamp'])
const messageTargetId = ref<string | null>(null)
const notificationsOpen = ref(false)
const toast = ref('')
const unreadCount = ref(2)
let toastTimer: ReturnType<typeof setTimeout> | null = null

const activeItem = computed(() => allItems.value.find(item => item.id === activeItemId.value) ?? null)

function navigate(next: string) {
  page.value = next
  notificationsOpen.value = false
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function openDetail(id: string) {
  activeItemId.value = id
  navigate('detail')
}

function openChat(id?: string) {
  messageTargetId.value = id ?? null
  unreadCount.value = 0
  navigate('messages')
}

function openExchange(id: string) {
  openChat(id)
  showToast('已进入会话，可以向对方提出换物意向')
}

function toggleFavorite(id: string) {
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

function publishItem(items: Listing[]) {
  allItems.value = [...items, ...allItems.value]
  navigate('market')
  search.value = ''
  showToast(`已发布 ${items.length} 件闲置（本地演示），可在广场查看`)
}

function searchAll(value: string) {
  search.value = value
  if (page.value !== 'market') page.value = 'market'
}

onBeforeUnmount(() => { if (toastTimer) clearTimeout(toastTimer) })
</script>

<template>
  <SiteHeader :active="page" :search-value="search" :favorite-count="favorites.length" :unread-count="unreadCount" @navigate="navigate" @search="searchAll" @chat="openChat()" @notifications="notificationsOpen = !notificationsOpen" />
  <main id="main-content" class="page-root" :class="{ 'page-root-messages': page === 'messages' }">
    <MarketplaceView v-if="page === 'market'" :items="allItems" :favorites="favorites" :search="search" @open="openDetail" @favorite="toggleFavorite" @chat="openChat" @publish="navigate('publish')" @switch="navigate" @clear-search="search = ''" />
    <ProductDetailView v-else-if="page === 'detail'" :item="activeItem" :favorite="favorites.includes(activeItemId)" @back="navigate('market')" @favorite="toggleFavorite" @chat="openChat" @exchange="openExchange" />
    <PublishView v-else-if="page === 'publish'" @back="navigate('market')" @published="publishItem" />
    <ProfileView v-else-if="page === 'profile'" :items="allItems" :favorites="favorites" @switch="navigate" @detail="openDetail" @favorite="toggleFavorite" @chat="openChat" @toast="showToast" />
    <MessagesView v-else-if="page === 'messages'" :items="allItems" :initial-item-id="messageTargetId" @back="navigate('market')" @detail="openDetail" @toast="showToast" />
    <CommunityView v-else :kind="page" :items="allItems" :favorites="favorites" @switch="navigate" @detail="openDetail" @favorite="toggleFavorite" @chat="openChat" @toast="showToast" />
  </main>

  <footer v-if="page !== 'messages'" class="site-footer"><div class="container-wide footer-layout"><div class="footer-brand"><span class="footer-mark"><HeartHandshake :size="23" /></span><span><strong>Campus Loop</strong><small>中南大学校园闲置互助平台</small></span></div><div class="footer-links"><button @click="navigate('market')">闲置广场</button><button @click="navigate('skills')">技能互助</button><button @click="navigate('donate')">公益快捐</button><button @click="navigate('profile')">个人中心</button></div><div class="footer-sign"><ShieldCheck :size="15" /> 中南大学课程项目 UI 演示 · 非学校官方平台</div></div></footer>

  <div v-if="notificationsOpen" class="notification-popover"><div class="notification-head"><strong><Bell :size="18" /> 消息通知</strong><button @click="notificationsOpen = false" aria-label="关闭通知"><X :size="17" /></button></div><div class="notification-item"><span><BadgeCheck :size="18" /></span><div><strong>欢迎来到 Campus Loop</strong><p>这里是中南大学校园互助平台的 UI 演示版本。</p><small>刚刚</small></div></div><div class="notification-item"><span><HeartHandshake :size="18" /></span><div><strong>换物面交提醒</strong><p>示例订单已预约明天 18:00 校内面交。</p><small>15 分钟前</small></div></div><button class="notification-all" @click="notificationsOpen = false; navigate('exchange')">查看流转记录 <ArrowUpRight :size="16" /></button></div>
  <Transition name="toast"><div v-if="toast" class="toast-message" role="status"><CheckCircle2 :size="19" /> {{ toast }} <button aria-label="关闭提示" @click="toast = ''"><X :size="15" /></button></div></Transition>
</template>
