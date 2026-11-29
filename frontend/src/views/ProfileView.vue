<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeftRight, ArrowUpRight, BadgeCheck, ChevronRight, FileCheck2, Gift, Heart, Package, Plus, ShieldCheck, Star, UserRound, Settings2, MapPin } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import ProductCard from '../components/ProductCard.vue'

const props = defineProps<{ items: Listing[]; favorites: string[] }>()
const emit = defineEmits<{ switch: [page: string]; detail: [id: string]; favorite: [id: string]; chat: [id: string]; toast: [text: string] }>()
const tab = ref('我的收藏')
const favoriteItems = computed(() => props.items.filter(item => props.favorites.includes(item.id)))
const myItems = computed(() => props.items.filter(item => item.seller === '我'))
const tabs = [
  { name: '我的收藏', icon: Heart },
  { name: '我的发布', icon: Package },
  { name: '我的流转', icon: ArrowLeftRight },
  { name: '诚信档案', icon: ShieldCheck },
  { name: '捐赠凭证', icon: Gift },
]
</script>

<template>
  <div class="container-wide profile-page">
    <div class="page-breadcrumb"><span>中南大学</span><ChevronRight :size="13" /><strong>个人中心</strong></div>
    <div class="profile-hero"><div class="profile-identity"><span class="profile-avatar-large">瑞</span><div><span class="profile-role"><BadgeCheck :size="15" /> 校园认证学生 · 演示账号</span><h1>瑞同学 <span>👋</span></h1><p><MapPin :size="15" /> 中南大学 · 新校区 <span>·</span> 加入 Campus Loop，一起循环好物</p></div></div><div class="profile-hero-stats"><div><strong>820</strong><span>诚信积分</span></div><div><strong>{{ myItems.length + 12 }}</strong><span>累计发布</span></div><div><strong>{{ favorites.length }}</strong><span>收藏好物</span></div></div></div>
    <div class="profile-workspace"><aside class="profile-sidebar"><h3>个人中心</h3><button v-for="entry in tabs" :key="entry.name" :class="{ active: tab === entry.name }" @click="tab = entry.name"><component :is="entry.icon" :size="19" /><span>{{ entry.name }}</span><ChevronRight :size="15" /></button><div class="profile-sidebar-divider" /><h3>其他入口</h3><button @click="emit('switch','admin')"><Settings2 :size="19" /><span>管理员演示</span><ChevronRight :size="15" /></button><button @click="emit('toast', '演示模式下暂不支持修改账号设置')"><UserRound :size="19" /><span>账号设置</span><ChevronRight :size="15" /></button></aside>
      <div class="profile-content"><div class="profile-content-title"><div><h2>{{ tab }}</h2><p v-if="tab === '我的收藏'">遇见喜欢的好物，先收藏起来慢慢看</p><p v-else-if="tab === '我的发布'">管理你发布的闲置物品</p><p v-else>校园流转的每一步，都值得被认真记录</p></div><button v-if="tab === '我的发布'" class="btn-blue" @click="emit('switch','publish')"><Plus :size="16" /> 发布新闲置</button></div>
        <template v-if="tab === '我的收藏' || tab === '我的发布'"><div v-if="(tab === '我的收藏' ? favoriteItems : myItems).length" class="products-grid profile-products"><ProductCard v-for="item in (tab === '我的收藏' ? favoriteItems : myItems)" :key="item.id" :item="item" :favorite="favorites.includes(item.id)" @open="emit('detail', $event)" @favorite="emit('favorite', $event)" @chat="emit('chat', $event)" /></div><div v-else class="profile-empty"><span><Heart v-if="tab === '我的收藏'" :size="38" /><Package v-else :size="38" /></span><h3>{{ tab === '我的收藏' ? '还没有收藏的好物' : '你还没有发布闲置' }}</h3><p>{{ tab === '我的收藏' ? '去广场看看，有喜欢的点亮小爱心。' : '让你的闲置物品遇见需要它的同学。' }}</p><button class="btn-blue" @click="emit('switch', tab === '我的收藏' ? 'market' : 'publish')">{{ tab === '我的收藏' ? '逛逛闲置广场' : '发布第一件闲置' }} <ArrowUpRight :size="16" /></button></div></template>
        <template v-if="tab === '我的流转'"><div class="profile-record"><span class="record-icon"><ArrowLeftRight :size="23" /></span><span><strong>米家护眼台灯 Pro</strong><small>流转编号 EX20261121001 · 待面交核销</small></span><span class="record-badge">进行中</span><button @click="emit('switch','exchange')">查看进度 <ChevronRight :size="15" /></button></div><div class="profile-record"><span class="record-icon pale"><BadgeCheck :size="23" /></span><span><strong>高等数学教材两本</strong><small>流转编号 EX20261115008 · 已完成</small></span><span class="record-badge done">已完成</span><button @click="emit('switch','exchange')">查看详情 <ChevronRight :size="15" /></button></div></template>
        <template v-if="tab === '诚信档案'"><div class="credit-panel"><div class="credit-score"><small>当前诚信积分</small><strong>820 <span>/ 1000</span></strong><div class="credit-bar"><span /></div><p><ShieldCheck :size="16" /> 诚信表现良好 · 可正常发布与流转</p></div><div class="credit-rules"><h3>积分记录（示例）</h3><div><span><BadgeCheck :size="17" /> 完成一次校内交换</span><strong>+5</strong></div><div><span><Star :size="17" /> 获得一条好评</span><strong>+3</strong></div><div><span><Package :size="17" /> 发布真实物品</span><strong>+2</strong></div></div></div></template>
        <template v-if="tab === '捐赠凭证'"><div class="donation-certificate"><span class="certificate-icon"><FileCheck2 :size="33" /></span><div><small>捐赠凭证 · 示例</small><h3>旧书新知计划</h3><p>凭证编号 DN20261121004</p><p>校园公益社团已登记接收教材 2 件（演示）</p></div><button class="btn-outline-blue" @click="emit('toast', '电子凭证下载需正式版服务端生成 PDF')">查看凭证 <ChevronRight :size="16" /></button></div></template>
      </div>
    </div>
  </div>
</template>
