<script setup lang="ts">
import { Search, MessageCircle, Bell, Heart, Plus, MapPin, ChevronDown, Menu } from 'lucide-vue-next'
import { computed, ref } from 'vue'
import { useAuthStore } from '../stores/auth'

defineProps<{
  active: string
  searchValue: string
  favoriteCount: number
  unreadCount: number
}>()

const emit = defineEmits<{
  navigate: [page: string]
  search: [value: string]
  chat: []
  notifications: []
}>()

const mobileMenu = ref(false)
const auth = useAuthStore()
const publicTabs = [
  { id: 'market', label: '闲置广场' },
  { id: 'skills', label: '技能互助' },
  { id: 'donate', label: '闲置快捐' },
  { id: 'urgent', label: '加急专区' },
  { id: 'events', label: '换物集市' },
]
const tabs = computed(() => {
  if (auth.isAdmin) return [
    { id: 'admin', label: '运营看板' }, { id: 'admin-audit', label: '身份复核' },
  ]
  if (auth.isClub) return [{ id: 'club', label: '社团捐赠工作台' }]
  return auth.isVerifiedStudent ? [...publicTabs, { id: 'exchange', label: '我的流转' }] : publicTabs
})
const avatar = computed(() => (auth.user?.realName || auth.user?.username)?.slice(0, 1))

function navigate(page: string) {
  mobileMenu.value = false
  emit('navigate', page)
}
</script>

<template>
  <header class="site-header">
    <div class="header-main container-wide">
      <button class="brand" type="button" @click="navigate('market')" aria-label="返回 Campus Loop 首页">
        <span class="brand-name">
          <strong>Campus Loop<span class="brand-mark">.</span></strong>
          <small>校园闲置互助</small>
        </span>
      </button>

      <label class="header-search" aria-label="搜索校园闲置物品">
        <Search :size="20" class="search-icon" />
        <input :value="searchValue" type="search" placeholder="搜索你想要的闲置、教材、技能..." @input="emit('search', ($event.target as HTMLInputElement).value)" @keyup.enter="navigate('market')" />
        <button type="button" class="search-submit" @click="navigate('market')">搜索</button>
      </label>

      <div class="header-tools">
        <button class="campus-picker" type="button" title="演示校区：中南大学" @click="navigate('market')"><MapPin :size="17" /><span>中南大学</span><ChevronDown :size="13" /></button>
        <button v-if="auth.isVerifiedStudent" class="icon-button" type="button" aria-label="我的收藏" @click="navigate('profile')"><Heart :size="20" /><span v-if="favoriteCount" class="tiny-indicator" /></button>
        <button v-if="auth.isVerifiedStudent" class="icon-button" :class="{ active: active === 'messages' }" type="button" aria-label="进入站内私信页面" @click="emit('chat')"><MessageCircle :size="20" /><span v-if="unreadCount" class="unread-count">{{ unreadCount }}</span></button>
        <button v-if="auth.isVerifiedStudent" class="icon-button" type="button" aria-label="通知" @click="emit('notifications')"><Bell :size="20" /><span class="tiny-indicator" /></button>
        <button v-if="avatar" class="avatar-button" type="button" aria-label="个人中心" @click="navigate('profile')"><span>{{ avatar }}</span></button>
        <button v-else class="auth-secondary" type="button" @click="navigate('login')">登录</button>
      </div>
    </div>

    <nav class="nav-shell" aria-label="业务导航">
      <div class="container-wide nav-inner">
        <button class="mobile-menu-button" type="button" @click="mobileMenu = !mobileMenu"><Menu :size="20" /> 业务导航</button>
        <div class="nav-tabs" :class="{ 'is-open': mobileMenu }">
          <button v-for="tab in tabs" :key="tab.id" type="button" class="nav-tab" :class="{ active: active === tab.id || (active === 'detail' && tab.id === 'market') }" @click="navigate(tab.id)">{{ tab.label }}</button>
        </div>
        <button v-if="!auth.isClub && !auth.isAdmin" class="publish-top" type="button" @click="navigate('publish')"><Plus :size="17" :stroke-width="2.5" /> 发布闲置</button>
      </div>
    </nav>
  </header>
</template>
