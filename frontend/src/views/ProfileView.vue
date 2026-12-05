<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeftRight, ArrowUpRight, BadgeCheck, ChevronRight, FileCheck2, Gift, Heart, Package, Plus, MapPin } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import ProductCard from '../components/ProductCard.vue'
import CampusAuthForm from '../components/CampusAuthForm.vue'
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
const tabs = [
  { name: '我的收藏', icon: Heart },
  { name: '我的发布', icon: Package },
  { name: '我的流转', icon: ArrowLeftRight },
  { name: '捐赠凭证', icon: Gift },
]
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
      <CampusAuthForm v-if="auth.user?.role === 'student'" :key="auth.user.userId" />
      <section class="auth-panel" aria-labelledby="account-security-title">
        <div class="auth-panel-heading">
          <h2 id="account-security-title">账号安全</h2>
          <button class="auth-secondary" type="button" :disabled="signingOut" @click="signOut">退出登录</button>
        </div>
        <RouterLink class="auth-secondary" to="/credit">查看诚信积分档案</RouterLink>
        <p v-if="logoutError" class="auth-error" role="alert">{{ logoutError }}</p>
      </section>
    </div>
    <div v-if="auth.isVerifiedStudent" class="profile-workspace"><aside class="profile-sidebar"><h3>个人中心</h3><button v-for="entry in tabs" :key="entry.name" :class="{ active: tab === entry.name }" @click="tab = entry.name"><component :is="entry.icon" :size="19" /><span>{{ entry.name }}</span><ChevronRight :size="15" /></button></aside>
      <div class="profile-content"><div class="profile-content-title"><div><h2>{{ tab }}</h2><p v-if="tab === '我的收藏'">遇见喜欢的好物，先收藏起来慢慢看</p><p v-else-if="tab === '我的发布'">管理你发布的闲置物品</p><p v-else>校园流转的每一步，都值得被认真记录</p></div><button v-if="tab === '我的发布'" class="btn-blue" @click="emit('switch','publish')"><Plus :size="16" /> 发布新闲置</button></div>
        <template v-if="tab === '我的收藏' || tab === '我的发布'"><div v-if="(tab === '我的收藏' ? favoriteItems : myItems).length" class="products-grid profile-products"><ProductCard v-for="item in (tab === '我的收藏' ? favoriteItems : myItems)" :key="item.id" :item="item" :favorite="favorites.includes(item.id)" @open="emit('detail', $event)" @favorite="emit('favorite', $event)" @chat="emit('chat', $event)" /></div><div v-else class="profile-empty"><span><Heart v-if="tab === '我的收藏'" :size="38" /><Package v-else :size="38" /></span><h3>{{ tab === '我的收藏' ? '还没有收藏的好物' : '你还没有发布闲置' }}</h3><p>{{ tab === '我的收藏' ? '去广场看看，有喜欢的点亮小爱心。' : '让你的闲置物品遇见需要它的同学。' }}</p><button class="btn-blue" @click="emit('switch', tab === '我的收藏' ? 'market' : 'publish')">{{ tab === '我的收藏' ? '逛逛闲置广场' : '发布第一件闲置' }} <ArrowUpRight :size="16" /></button></div></template>
        <RouterLink v-if="tab === '我的流转'" class="auth-secondary" to="/orders">查看已完成流转与评价</RouterLink>
        <template v-if="tab === '捐赠凭证'"><div class="donation-certificate"><span class="certificate-icon"><FileCheck2 :size="33" /></span><div><small>捐赠凭证 · 示例</small><h3>旧书新知计划</h3><p>凭证编号 DN20261121004</p><p>校园公益社团已登记接收教材 2 件（演示）</p></div><button class="btn-outline-blue" @click="emit('toast', '电子凭证下载需正式版服务端生成 PDF')">查看凭证 <ChevronRight :size="16" /></button></div></template>
      </div>
    </div>
  </div>
</template>
