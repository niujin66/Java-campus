<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowUpRight, ArrowLeftRight, BadgeCheck, ChevronRight, FilterX, SearchX, MapPin, MessageCircle, ShieldCheck, SlidersHorizontal, Grid2X2, ArrowDownUp } from 'lucide-vue-next'
import { categories, campuses, type Listing } from '../data/items'
import { filterListings, getSubcategories } from '../lib/catalog'
import ProductCard from '../components/ProductCard.vue'

const props = defineProps<{ items: Listing[]; favorites: string[]; search: string }>()
const emit = defineEmits<{
  open: [id: string]
  chat: [id: string]
  favorite: [id: string]
  publish: []
  switch: [page: string]
  clearSearch: []
}>()

const category = ref('全部')
const subcategory = ref('全部')
const campus = ref('全部校区')
const mode = ref('全部方式')
const maxPrice = ref('全部价格')
const sort = ref<'newest' | 'priceAsc' | 'priceDesc' | 'popular'>('newest')

const availableSubcategories = computed(() => getSubcategories(category.value))
const priceCaps: Record<string, number | undefined> = { '全部价格': undefined, '¥0 - 100': 100, '¥100 - 300': 300, '¥300 - 1000': 1000, '¥1000 以上': undefined }
const filtered = computed(() => filterListings(props.items, {
  keyword: props.search,
  category: category.value,
  subcategory: subcategory.value,
  campus: campus.value,
  mode: mode.value,
  minPrice: maxPrice.value === '¥1000 以上' ? 1000 : maxPrice.value === '¥100 - 300' ? 100 : maxPrice.value === '¥300 - 1000' ? 300 : undefined,
  maxPrice: priceCaps[maxPrice.value],
  sort: sort.value,
}))

watch(category, () => { subcategory.value = '全部' })

function clearFilters() {
  category.value = '全部'
  subcategory.value = '全部'
  campus.value = '全部校区'
  mode.value = '全部方式'
  maxPrice.value = '全部价格'
  sort.value = 'newest'
  emit('clearSearch')
}
</script>

<template>
  <div class="container-wide page-market">
    <div class="page-breadcrumb"><span>中南大学</span><ChevronRight :size="13" /><strong>闲置广场</strong><span class="breadcrumb-spacer" /><span class="breadcrumb-hint"><BadgeCheck :size="14" /> 仅面向校内同学的循环互助社区</span></div>

    <section class="hero-market">
      <div class="hero-copy">
        <span class="hero-eyebrow"><span class="eyebrow-dot" /> 中南大学 · CAMPUS LOOP</span>
        <h1>校园闲置与互助，<br /><span>从这里开始。</span></h1>
        <p>面向中南大学同学的闲置交流平台。<br />支持二手转让、以物换物及技能互助。</p>
        <div class="hero-actions"><button class="btn-blue" type="button" @click="emit('publish')">发布闲置 <ArrowUpRight :size="17" /></button><button class="btn-text-blue" type="button" @click="emit('switch', 'exchange')">查看流转流程 <ChevronRight :size="16" /></button></div>
        <div class="hero-trust"><span><ShieldCheck :size="15" /> 校园身份核验</span><span><ArrowLeftRight :size="15" /> 以物易物优先</span><span><MapPin :size="15" /> 校内当面交接</span></div>
      </div>
      <div class="hero-art" aria-hidden="true">
        <span class="hero-graphic-index">CSU / 2026</span>
        <span class="hero-graphic-word">LOOP<span>.</span></span>
        <div class="hero-graphic-foot"><span>SECONDHAND<br />& EXCHANGE</span><span>中南大学<br />校园闲置互助平台</span></div>
      </div>
    </section>

    <section class="category-section" aria-label="商品品类">
      <div class="section-heading"><div><span class="section-eyebrow">CATEGORIES</span><h2>按物品类别查找</h2></div><span class="section-note">选择类别后可进一步筛选细分品类</span></div>
      <div class="category-grid">
        <button type="button" v-for="cat in categories" :key="cat.name" class="category-tile" :class="{ chosen: category === cat.name }" @click="category = category === cat.name ? '全部' : cat.name">
          <span>{{ cat.name }}</span>
        </button>
      </div>
    </section>

    <section class="discover-section" aria-label="校园闲置浏览">
      <div class="section-heading discover-heading"><div><span class="section-eyebrow">LATEST LISTINGS</span><h2>最新发布 <span class="heading-accent">/</span> <span class="heading-subtitle">校园闲置</span></h2></div><span class="verified-listings"><span /> 在架物品 · 演示数据</span></div>
      <div class="discover-layout">
        <aside class="filter-panel">
          <div class="filter-panel-top"><strong><SlidersHorizontal :size="19" /> 筛选条件</strong><button type="button" @click="clearFilters">重置</button></div>
          <div class="filter-group"><h3>校区位置</h3><div class="filter-list"><button v-for="place in campuses" :key="place" type="button" :class="{ picked: campus === place }" @click="campus = place"><span class="radio-circle" />{{ place }}</button></div></div>
          <div class="filter-group"><h3>流转方式</h3><div class="filter-list"><button v-for="value in ['全部方式', '换物优先', '支持换物', '低价转让', '技能换物']" :key="value" type="button" :class="{ picked: mode === value }" @click="mode = value"><span class="radio-circle" />{{ value }}</button></div></div>
          <div class="filter-group price-filter"><h3>价格区间</h3><div class="price-chip-grid"><button v-for="value in ['全部价格', '¥0 - 100', '¥100 - 300', '¥300 - 1000', '¥1000 以上']" :key="value" type="button" :class="{ picked: maxPrice === value }" @click="maxPrice = value">{{ value }}</button></div></div>
          <div class="filter-info"><ShieldCheck :size="19" /><div><strong>交易安全小贴士</strong><p>优先选择校内公共场所面交，交易前核对实物与瑕疵。</p></div></div>
        </aside>

        <div class="results-panel">
          <div v-if="category !== '全部'" class="subcategory-panel"><div class="subcategory-top"><strong>{{ category }}</strong><span>细分类目</span></div><div class="subcategory-chips"><button type="button" :class="{ selected: subcategory === '全部' }" @click="subcategory = '全部'">全部</button><button v-for="sub in availableSubcategories" :key="sub" type="button" :class="{ selected: subcategory === sub }" @click="subcategory = sub">{{ sub }}</button></div></div>
          <div class="results-toolbar"><div><strong>{{ category === '全部' ? '全部闲置' : category }}</strong><span>共 <b>{{ filtered.length }}</b> 件物品</span></div><div class="sort-controls"><span><Grid2X2 :size="16" /> 卡片浏览</span><label><ArrowDownUp :size="15" /><select v-model="sort" aria-label="排序方式"><option value="newest">最新发布</option><option value="popular">最多收藏</option><option value="priceAsc">价格从低到高</option><option value="priceDesc">价格从高到低</option></select></label></div></div>
          <div v-if="filtered.length" class="products-grid"><ProductCard v-for="item in filtered" :key="item.id" :item="item" :favorite="favorites.includes(item.id)" @open="emit('open', $event)" @favorite="emit('favorite', $event)" @chat="emit('chat', $event)" /></div>
          <div v-else class="empty-results"><div class="empty-icon"><SearchX :size="36" /></div><h3>暂时没有找到符合条件的闲置</h3><p>试试其他关键词，或放宽校区、品类与价格筛选。</p><button class="btn-blue" type="button" @click="clearFilters"><FilterX :size="16" /> 清除筛选</button></div>
          <div v-if="filtered.length" class="results-bottom"><span>已显示全部符合条件的物品</span><button type="button" @click="emit('publish')">发布闲置 <ArrowUpRight :size="15" /></button></div>
        </div>
      </div>
    </section>
    <section class="how-it-works"><div class="how-header"><div><span class="section-eyebrow">HOW IT WORKS</span><h2>物品流转流程</h2></div><button type="button" @click="emit('switch', 'exchange')">查看完整流程 <ChevronRight :size="16" /></button></div><div class="how-grid"><div><span class="how-icon"><SearchX :size="21" /></span><strong>查找物品</strong><p>按品类、校区、价格精确查找</p></div><div><span class="how-icon"><MessageCircle :size="21" /></span><strong>私信沟通</strong><p>在会话里沟通细节，确认意向</p></div><div><span class="how-icon"><BadgeCheck :size="21" /></span><strong>校内面交</strong><p>预约时间与地点，核对实物后交接</p></div></div></section>
  </div>
</template>

