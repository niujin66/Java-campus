<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowDownUp, ChevronDown, ChevronLeft, ChevronRight, Clock3, FilterX, Layers, Loader2,
  MapPin, Package, RotateCcw, Search, SearchX, SlidersHorizontal, Sparkles,
} from 'lucide-vue-next'
import { ITEM_CATEGORY_TREE, isUrgentActive, type ItemCategoryNode, type ItemListingKind, type ItemTradeMode } from '../api/item'
import { ApiError } from '../api/http'
import {
  fetchItemCategories, fetchItemSearch,
  type ItemSearchResultVO, type ItemSearchSort, type ItemSummaryVO,
} from '../api/search'
import { campuses } from '../data/items'
import { formatPrice } from '../lib/catalog'

/** 页面 03「物品检索与筛选」：B27 多条件检索 + B28 分类树。 */
const router = useRouter()

const PAGE_SIZE = 12
const CAMPUS_OPTIONS = campuses.filter(name => name !== '全部校区')
const CONDITION_OPTIONS = ['全新未拆', '九成新', '八成新', '七成新', '状态良好']

type TradeModeFilter = ItemTradeMode | ''
type ListingKindFilter = ItemListingKind | ''

interface Filters {
  campus: string | null
  categoryId: number | null
  tradeMode: TradeModeFilter
  allowSkill: boolean
  listingKind: ListingKindFilter
  urgentOnly: boolean
  conditionLevel: string
  sort: ItemSearchSort
}

const filters = reactive<Filters>({
  campus: null,
  categoryId: null,
  tradeMode: '',
  allowSkill: false,
  listingKind: '',
  urgentOnly: false,
  conditionLevel: '',
  sort: 'latest',
})

const categories = ref<ItemCategoryNode[]>(ITEM_CATEGORY_TREE)
const categoryError = ref('')
const expandedCategories = ref<number[]>([])
const draftKeyword = ref('')
const appliedKeyword = ref('')
const page = ref(1)
const loading = ref(false)
const loadError = ref('')
const resultAnchor = ref<HTMLElement | null>(null)
const brokenCovers = ref<Record<number, boolean>>({})

const emptyResult = (): ItemSearchResultVO => ({
  list: [],
  total: 0,
  pages: 0,
  page: 1,
  pageSize: PAGE_SIZE,
  batchRemaining: null,
  recommendations: [],
  emptyTip: null,
})

const result = ref<ItemSearchResultVO>(emptyResult())
let requestSeq = 0

const activeFilterCount = computed(() => {
  let count = appliedKeyword.value ? 1 : 0
  if (filters.campus) count++
  if (filters.categoryId != null) count++
  if (filters.tradeMode) count++
  if (filters.allowSkill) count++
  if (filters.listingKind) count++
  if (filters.urgentOnly) count++
  if (filters.conditionLevel) count++
  return count
})

const pageButtons = computed<Array<number | '…'>>(() => {
  const pages = result.value.pages
  if (pages <= 7) return Array.from({ length: pages }, (_, index) => index + 1)
  const candidates = new Set<number>([1, pages, page.value - 1, page.value, page.value + 1])
  if (page.value <= 3) [2, 3, 4].forEach(value => candidates.add(value))
  if (page.value >= pages - 2) [pages - 1, pages - 2, pages - 3].forEach(value => candidates.add(value))
  const sorted = [...candidates].filter(value => value >= 1 && value <= pages).sort((a, b) => a - b)
  const output: Array<number | '…'> = []
  let previous = 0
  for (const value of sorted) {
    if (previous && value - previous > 1) output.push('…')
    output.push(value)
    previous = value
  }
  return output
})

const resultsTitle = computed(() => {
  if (appliedKeyword.value) return `“${appliedKeyword.value}”的搜索结果`
  return '在售闲置'
})

function hasCover(item: ItemSummaryVO): boolean {
  return !!item.coverUrl && !brokenCovers.value[item.id]
}

function markCoverBroken(id: number) {
  brokenCovers.value[id] = true
}

function displayPrice(price: number | null): string {
  if (price === null || price === undefined) return '面议'
  const value = Number(price)
  return Number.isFinite(value) ? formatPrice(value) : '面议'
}

function modeLabel(item: ItemSummaryVO): string {
  return item.tradeMode === 'consign' ? '低价转让' : '换物'
}

function isUrgent(item: ItemSummaryVO): boolean {
  return !!item.urgentUntil && isUrgentActive(item.urgentUntil)
}

function sellerInitial(item: ItemSummaryVO): string {
  return item.ownerName?.trim().slice(0, 1) || '校'
}

function showBatch(item: ItemSummaryVO): boolean {
  return !!item.batchKey && item.batchRemaining !== null
}

function toggleCategory(id: number) {
  expandedCategories.value = expandedCategories.value.includes(id)
    ? expandedCategories.value.filter(value => value !== id)
    : [...expandedCategories.value, id]
}

function categoryExpanded(id: number): boolean {
  return expandedCategories.value.includes(id)
}

async function loadCategories() {
  categoryError.value = ''
  try {
    const list = await fetchItemCategories()
    if (list?.length) {
      categories.value = list
    } else {
      categoryError.value = '分类接口暂无数据，已使用本地分类。'
    }
  } catch {
    categoryError.value = '分类接口暂不可用，已使用本地分类。'
  }
}

function searchParams() {
  return {
    keyword: appliedKeyword.value || undefined,
    categoryId: filters.categoryId,
    campus: filters.campus,
    tradeMode: filters.tradeMode,
    allowSkill: filters.allowSkill ? 1 as const : undefined,
    urgent: filters.urgentOnly ? true : undefined,
    listingKind: filters.listingKind,
    conditionLevel: filters.conditionLevel || undefined,
    sort: filters.sort,
    page: page.value,
    pageSize: PAGE_SIZE,
  }
}

async function loadResults() {
  const seq = ++requestSeq
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchItemSearch(searchParams())
    if (seq !== requestSeq) return
    result.value = {
      ...data,
      list: data.list ?? [],
      recommendations: data.recommendations ?? [],
    }
  } catch (cause) {
    if (seq !== requestSeq) return
    loadError.value = cause instanceof ApiError || cause instanceof Error
      ? cause.message
      : '检索失败，请稍后重试'
    result.value = emptyResult()
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function submitSearch() {
  const next = draftKeyword.value.trim()
  if (next === appliedKeyword.value) {
    if (page.value !== 1) {
      page.value = 1
      void loadResults()
    }
    return
  }
  appliedKeyword.value = next
}

function clearFilters() {
  filters.categoryId = null
  filters.tradeMode = ''
  filters.allowSkill = false
  filters.listingKind = ''
  filters.urgentOnly = false
  filters.conditionLevel = ''
  filters.sort = 'latest'
  draftKeyword.value = ''
  appliedKeyword.value = ''
  page.value = 1
  // 校区是用户刻意保留的上下文，不在此处清除。
}

async function goPage(next: number) {
  if (loading.value || next < 1 || next > result.value.pages || next === page.value) return
  page.value = next
  await loadResults()
  resultAnchor.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

function openDetail(id: number) {
  void router.push({ name: 'item-detail', params: { id: String(id) } })
}

watch(
  () => [
    filters.campus, filters.categoryId, filters.tradeMode, filters.allowSkill,
    filters.listingKind, filters.urgentOnly, filters.conditionLevel, filters.sort,
    appliedKeyword.value,
  ],
  () => {
    page.value = 1
    void loadResults()
  },
)

onMounted(() => {
  void loadCategories()
  void loadResults()
})
</script>

<template>
  <div class="container-wide page-search">
    <section class="search-head">
      <div class="search-head-copy">
        <span class="search-eyebrow">SEARCH / 03</span>
        <h1>找到下一件<span>值得带走</span>的闲置</h1>
        <p>按校区、分类、流转方式与成色逐层筛选，所有条件都在服务端组合执行。</p>
      </div>
      <form class="search-form" role="search" @submit.prevent="submitSearch">
        <Search :size="19" />
        <input
          v-model="draftKeyword"
          type="search"
          aria-label="搜索物品标题或描述"
          placeholder="搜索物品标题或描述，例如：教材、台灯、相机"
          maxlength="80"
        />
        <button type="submit">搜索</button>
      </form>
    </section>

    <div class="search-layout">
      <aside class="filter-panel" aria-label="筛选条件">
        <div class="filter-panel-head">
          <strong><SlidersHorizontal :size="17" /> 筛选条件 <em v-if="activeFilterCount">{{ activeFilterCount }}</em></strong>
          <button type="button" @click="clearFilters"><RotateCcw :size="14" /> 重置</button>
        </div>

        <section class="filter-group">
          <h3>校区位置</h3>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: !filters.campus }" @click="filters.campus = null">全部校区</button>
            <button
              v-for="campus in CAMPUS_OPTIONS"
              :key="campus"
              type="button"
              class="filter-pill"
              :class="{ active: filters.campus === campus }"
              @click="filters.campus = campus"
            >{{ campus }}</button>
          </div>
        </section>

        <section class="filter-group">
          <h3>物品分类 <small>8 大类</small></h3>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: filters.categoryId === null }" @click="filters.categoryId = null">全部品类</button>
          </div>
          <div class="category-tree">
            <div v-for="category in categories" :key="category.id" class="category-node">
              <div class="category-row">
                <button
                  type="button"
                  class="filter-pill category-name"
                  :class="{ active: filters.categoryId === category.id }"
                  @click="filters.categoryId = category.id"
                >{{ category.name }}</button>
                <button
                  v-if="category.children?.length"
                  type="button"
                  class="category-toggle"
                  :aria-expanded="categoryExpanded(category.id)"
                  :aria-label="`${categoryExpanded(category.id) ? '收起' : '展开'}${category.name}子类`"
                  @click="toggleCategory(category.id)"
                ><ChevronDown :size="15" :class="{ rotated: categoryExpanded(category.id) }" /></button>
              </div>
              <div v-if="category.children?.length && categoryExpanded(category.id)" class="category-children">
                <button
                  v-for="child in category.children"
                  :key="child.id"
                  type="button"
                  class="filter-pill child-pill"
                  :class="{ active: filters.categoryId === child.id }"
                  @click="filters.categoryId = child.id"
                >{{ child.name }}</button>
              </div>
            </div>
          </div>
          <p v-if="categoryError" class="filter-hint">{{ categoryError }}</p>
        </section>

        <section class="filter-group">
          <h3>流转方式</h3>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: !filters.tradeMode }" @click="filters.tradeMode = ''">不限</button>
            <button type="button" class="filter-pill" :class="{ active: filters.tradeMode === 'exchange' }" @click="filters.tradeMode = 'exchange'">以物换物</button>
            <button type="button" class="filter-pill" :class="{ active: filters.tradeMode === 'consign' }" @click="filters.tradeMode = 'consign'">低价转让</button>
          </div>
        </section>

        <section class="filter-group">
          <h3>技能换物</h3>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: !filters.allowSkill }" @click="filters.allowSkill = false">不限</button>
            <button type="button" class="filter-pill" :class="{ active: filters.allowSkill }" @click="filters.allowSkill = true">支持技能换物</button>
          </div>
        </section>

        <section class="filter-group">
          <h3>加急方向</h3>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: !filters.listingKind }" @click="filters.listingKind = ''">全部方向</button>
            <button type="button" class="filter-pill" :class="{ active: filters.listingKind === 'wanted' }" @click="filters.listingKind = 'wanted'">加急求购</button>
            <button type="button" class="filter-pill" :class="{ active: filters.listingKind === 'offer' }" @click="filters.listingKind = 'offer'">出物</button>
          </div>
          <label class="urgent-toggle">
            <input v-model="filters.urgentOnly" type="checkbox" />
            <span>仅看未过期的加急物品</span>
          </label>
        </section>

        <details class="condition-fold">
          <summary>
            <span>成色</span>
            <small>{{ filters.conditionLevel || '全部成色' }}</small>
            <ChevronDown :size="15" />
          </summary>
          <div class="pill-wrap">
            <button type="button" class="filter-pill" :class="{ active: !filters.conditionLevel }" @click="filters.conditionLevel = ''">不限</button>
            <button
              v-for="condition in CONDITION_OPTIONS"
              :key="condition"
              type="button"
              class="filter-pill"
              :class="{ active: filters.conditionLevel === condition }"
              @click="filters.conditionLevel = condition"
            >{{ condition }}</button>
          </div>
        </details>

        <p class="filter-note"><Clock3 :size="14" /> 过期加急求购会自动退出公开列表。</p>
      </aside>

      <section class="results-pane" aria-live="polite">
        <div ref="resultAnchor" class="results-toolbar">
          <div>
            <h2>{{ resultsTitle }}</h2>
            <p>共 <strong>{{ result.total }}</strong> 件在售物品<template v-if="result.pages"> · 第 {{ page }} / {{ result.pages }} 页</template></p>
          </div>
          <label class="sort-control">
            <ArrowDownUp :size="15" />
            <span>排序</span>
            <select v-model="filters.sort" aria-label="排序方式">
              <option value="latest">最新发布</option>
              <option value="hot">最多浏览</option>
              <option value="price_asc">价格从低到高</option>
            </select>
          </label>
        </div>

        <div v-if="loadError" class="results-message error" role="alert">
          <SearchX :size="30" />
          <div><strong>检索暂时失败</strong><p>{{ loadError }}</p></div>
          <button type="button" @click="loadResults"><RotateCcw :size="14" /> 重试</button>
        </div>

        <div v-else-if="loading" class="results-message">
          <Loader2 :size="30" class="spin" />
          <div><strong>正在检索符合条件的物品</strong><p>筛选、分页与排序都在服务端执行。</p></div>
        </div>

        <template v-else>
          <div v-if="result.list.length" class="products-grid search-products">
            <article
              v-for="item in result.list"
              :key="item.id"
              class="product-card search-card"
              role="button"
              tabindex="0"
              :aria-label="`查看 ${item.title} 详情`"
              @click="openDetail(item.id)"
              @keydown.enter="openDetail(item.id)"
            >
              <div class="product-photo">
                <img
                  v-if="hasCover(item)"
                  :src="item.coverUrl ?? undefined"
                  :alt="item.title"
                  loading="lazy"
                  @error="markCoverBroken(item.id)"
                />
                <div v-else class="product-photo-fallback"><Package :size="60" /></div>
                <span class="image-mode-tag" :class="{ sell: item.tradeMode === 'consign' }">{{ modeLabel(item) }}</span>
                <span v-if="isUrgent(item)" class="urgent-badge">加急</span>
                <button
                  v-if="showBatch(item)"
                  type="button"
                  class="batch-badge"
                  :aria-label="`查看同批物品 ${item.title} 的单件详情`"
                  @click.stop="openDetail(item.id)"
                ><Layers :size="13" /> 同批余 {{ item.batchRemaining }} 件</button>
              </div>
              <div class="product-body">
                <h3 class="product-name">{{ item.title }}</h3>
                <div class="product-details">
                  <span>{{ item.conditionLevel || '成色未填' }}</span>
                  <span class="dot-separator">·</span>
                  <span><MapPin :size="12" />{{ item.campus || '校区未填' }}</span>
                </div>
                <div class="price-row">
                  <strong class="product-price">{{ displayPrice(item.price) }}</strong>
                  <span v-if="item.allowSkill === 1" class="skill-badge">可技能换</span>
                </div>
                <div class="product-footer">
                  <span class="seller-info">
                    <span class="seller-avatar">{{ sellerInitial(item) }}</span>
                    <span>{{ item.ownerName || '校园用户' }}</span>
                  </span>
                  <span class="batch-key-hint" v-if="showBatch(item)">批次物品可单件查看</span>
                </div>
              </div>
            </article>
          </div>

          <div v-else class="empty-state">
            <span class="empty-state-icon"><SearchX :size="34" /></span>
            <h3>{{ result.total === 0 ? '没有找到符合条件的物品' : '这一页暂时没有物品' }}</h3>
            <p>{{ result.emptyTip || (result.total === 0 ? '试着清除部分筛选条件，或换一个关键词。' : '可以回到第一页继续浏览。') }}</p>
            <button v-if="result.total === 0" type="button" class="clear-empty-button" @click="clearFilters">
              <FilterX :size="16" /> 清除条件（保留校区）
            </button>
            <button v-else type="button" class="clear-empty-button" @click="goPage(1)">
              <ChevronLeft :size="16" /> 回到第一页
            </button>

            <div v-if="result.recommendations.length" class="recommend-block">
              <div class="recommend-title"><Sparkles :size="15" /> 同分类推荐</div>
              <div class="recommend-grid">
                <article
                  v-for="item in result.recommendations"
                  :key="`rec-${item.id}`"
                  class="recommend-card"
                  role="button"
                  tabindex="0"
                  :aria-label="`查看推荐物品 ${item.title} 详情`"
                  @click="openDetail(item.id)"
                  @keydown.enter="openDetail(item.id)"
                >
                  <div class="recommend-cover">
                    <img
                      v-if="hasCover(item)"
                      :src="item.coverUrl ?? undefined"
                      :alt="item.title"
                      loading="lazy"
                      @error="markCoverBroken(item.id)"
                    />
                    <Package v-else :size="26" />
                  </div>
                  <div class="recommend-info">
                    <strong>{{ item.title }}</strong>
                    <small>{{ item.campus || '校区未填' }} · {{ item.conditionLevel || '成色未填' }}</small>
                    <span class="recommend-price">{{ displayPrice(item.price) }}</span>
                  </div>
                  <button
                    v-if="showBatch(item)"
                    type="button"
                    class="batch-badge recommend-batch"
                    aria-label="查看该批次单件详情"
                    @click.stop="openDetail(item.id)"
                  ><Layers :size="12" /> 同批余 {{ item.batchRemaining }} 件</button>
                </article>
              </div>
            </div>
          </div>

          <nav v-if="result.pages > 1" class="pagination" aria-label="检索结果分页">
            <button type="button" :disabled="page <= 1 || loading" @click="goPage(page - 1)"><ChevronLeft :size="16" /> 上一页</button>
            <template v-for="(value, index) in pageButtons" :key="`${value}-${index}`">
              <span v-if="value === '…'" class="page-ellipsis">…</span>
              <button
                v-else
                type="button"
                class="page-number"
                :class="{ active: value === page }"
                :aria-current="value === page ? 'page' : undefined"
                :disabled="loading"
                @click="goPage(value)"
              >{{ value }}</button>
            </template>
            <button type="button" :disabled="page >= result.pages || loading" @click="goPage(page + 1)">下一页 <ChevronRight :size="16" /></button>
          </nav>
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped>
.page-search {
  padding: 30px 0 76px;
  color: var(--ink-primary);
}

.search-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 28px;
  padding: 30px 0 26px;
  border-bottom: 1px solid var(--border);
}

.search-eyebrow {
  color: #C96442;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 2.4px;
}

.search-head-copy h1 {
  margin: 9px 0 9px;
  font-size: clamp(28px, 3vw, 38px);
  line-height: 1.28;
  letter-spacing: -1.2px;
  font-weight: 850;
  color: var(--ink-primary);
}

.search-head-copy h1 span { color: #C96442; }

.search-head-copy p {
  margin: 0;
  color: var(--ink-secondary);
  font-size: 14px;
}

.search-form {
  display: flex;
  align-items: center;
  flex: 0 1 560px;
  min-width: 320px;
  height: 50px;
  padding: 5px 6px 5px 16px;
  gap: 10px;
  border: 1px solid #DED7CA;
  border-radius: 10px;
  background: #fff;
  box-shadow: var(--shadow-xs);
}

.search-form:focus-within { border-color: #C96442; box-shadow: 0 0 0 3px rgba(201, 100, 66, .12); }
.search-form > svg { flex: none; color: #A88D80; }
.search-form input { flex: 1; min-width: 0; border: 0; outline: none; padding: 0; background: transparent; font-size: 14px; color: var(--ink-primary); }
.search-form input::placeholder { color: var(--ink-faint); }
.search-form button { flex: none; height: 38px; padding: 0 18px; border: 0; border-radius: 6px; background: #C96442; color: #fff; font-size: 13px; font-weight: 750; }
.search-form button:hover { background: #B25435; }

.search-layout { display: grid; grid-template-columns: 264px minmax(0, 1fr); gap: 34px; align-items: start; padding-top: 28px; }

.filter-panel {
  position: sticky;
  top: 16px;
  align-self: start;
  max-height: calc(100vh - 32px);
  overflow: auto;
  padding: 18px 17px 15px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: #fff;
}

.filter-panel-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 13px; border-bottom: 1px solid var(--border); }
.filter-panel-head strong { display: inline-flex; align-items: center; gap: 6px; font-size: 14px; }
.filter-panel-head strong em { min-width: 18px; padding: 1px 5px; border-radius: 20px; background: #FBF0EC; color: #C96442; font-size: 11px; font-style: normal; text-align: center; }
.filter-panel-head button { display: inline-flex; align-items: center; gap: 4px; border: 0; padding: 3px 0; background: transparent; color: var(--ink-muted); font-size: 12px; }
.filter-panel-head button:hover { color: #C96442; }

.filter-group { padding: 15px 0 3px; border-bottom: 1px solid #F0EBE2; }
.filter-group h3 { display: flex; align-items: baseline; gap: 7px; margin: 0 0 10px; font-size: 13px; font-weight: 800; color: var(--ink-primary); }
.filter-group h3 small { color: var(--ink-faint); font-size: 11px; font-weight: 500; }
.pill-wrap { display: flex; flex-wrap: wrap; gap: 7px; }

.filter-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 29px;
  padding: 4px 10px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: #fff;
  color: var(--ink-secondary);
  font-size: 12px;
  line-height: 1.35;
  transition: background .16s, border-color .16s, color .16s;
}

.filter-pill:hover { border-color: #E3B6A5; color: #B25435; }

.filter-pill.active {
  border-color: #C96442;
  background: #C96442;
  color: #fff;
  box-shadow: 0 2px 8px rgba(201, 100, 66, .18);
}

.category-tree { margin-top: 11px; }
.category-node { padding: 3px 0; }
.category-row { display: flex; align-items: center; gap: 2px; }
.category-name { max-width: calc(100% - 29px); }
.category-toggle { display: inline-flex; align-items: center; justify-content: center; width: 27px; height: 27px; flex: none; border: 0; border-radius: 50%; background: transparent; color: var(--ink-muted); }
.category-toggle:hover { background: var(--bg-subtle); color: var(--ink-primary); }
.category-toggle svg { transition: transform .16s; }
.category-toggle svg.rotated { transform: rotate(180deg); }
.category-children { display: flex; flex-wrap: wrap; gap: 6px; padding: 8px 0 5px 11px; border-left: 1px solid #EFE5DA; margin: 1px 0 2px 11px; }
.child-pill { min-height: 26px; padding: 3px 9px; font-size: 11px; }
.filter-hint { margin: 8px 0 0; color: #A5714A; font-size: 11px; line-height: 1.6; }

.urgent-toggle { display: flex; align-items: center; gap: 7px; margin-top: 11px; color: var(--ink-secondary); font-size: 12px; cursor: pointer; }
.urgent-toggle input { accent-color: #C96442; }

.condition-fold { padding: 14px 0 11px; border-bottom: 1px solid #F0EBE2; }
.condition-fold summary { display: flex; align-items: center; gap: 7px; list-style: none; cursor: pointer; font-size: 13px; font-weight: 800; color: var(--ink-primary); }
.condition-fold summary::-webkit-details-marker { display: none; }
.condition-fold summary small { margin-left: auto; color: var(--ink-faint); font-size: 11px; font-weight: 500; }
.condition-fold summary > svg { color: var(--ink-muted); transition: transform .16s; }
.condition-fold[open] summary > svg { transform: rotate(180deg); }
.condition-fold .pill-wrap { margin-top: 11px; }
.filter-note { display: flex; align-items: flex-start; gap: 6px; margin: 13px 0 0; color: var(--ink-muted); font-size: 11px; line-height: 1.6; }
.filter-note svg { flex: none; margin-top: 1px; color: #B57A56; }

.results-pane { min-width: 0; }
.results-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; padding: 3px 0 17px; border-bottom: 1px solid var(--border); scroll-margin-top: 24px; }
.results-toolbar h2 { margin: 0 0 6px; font-size: 22px; letter-spacing: -.5px; font-weight: 850; }
.results-toolbar p { margin: 0; color: var(--ink-muted); font-size: 12px; }
.results-toolbar p strong { color: #C96442; font-weight: 800; }
.sort-control { display: inline-flex; align-items: center; gap: 6px; height: 36px; padding: 0 9px 0 11px; border: 1px solid var(--border); border-radius: 8px; background: #fff; color: var(--ink-secondary); font-size: 12px; white-space: nowrap; }
.sort-control > svg { color: #A39284; }
.sort-control select { border: 0; outline: none; padding: 0 0 0 2px; background: transparent; color: var(--ink-primary); font-size: 12px; font-weight: 700; cursor: pointer; }

.results-message { display: flex; align-items: center; gap: 14px; min-height: 190px; margin-top: 20px; padding: 28px; border: 1px solid var(--border); border-radius: 12px; background: #fff; color: var(--ink-secondary); }
.results-message > svg { flex: none; color: #B58A71; }
.results-message strong { font-size: 15px; color: var(--ink-primary); }
.results-message p { margin: 6px 0 0; color: var(--ink-muted); font-size: 12px; }
.results-message.error { flex-wrap: wrap; border-color: #E8C3BA; background: #FFF9F7; }
.results-message.error button { display: inline-flex; align-items: center; gap: 5px; margin-left: auto; border: 1px solid #E1B4A7; border-radius: 7px; padding: 7px 12px; background: #fff; color: #B25435; font-size: 12px; font-weight: 700; }
.spin { animation: search-spin 1s linear infinite; }
@keyframes search-spin { to { transform: rotate(360deg); } }

.search-products { padding-top: 22px; }
.search-card { position: relative; }
.search-card .product-price { color: #22201D; font-size: 25px; }
.search-card .product-footer { min-height: 39px; }
.search-card .product-photo { background: #F4F0E8; }
.batch-badge { display: inline-flex; align-items: center; gap: 4px; border: 1px solid rgba(201, 100, 66, .35); border-radius: 5px; padding: 6px 8px; background: rgba(255, 252, 248, .96); color: #A84E31; font-size: 11px; font-weight: 800; line-height: 1.2; box-shadow: 0 2px 8px rgba(70, 40, 20, .12); }
.batch-badge:hover { background: #C96442; border-color: #C96442; color: #fff; }
.search-card .product-photo > .batch-badge { position: absolute; left: 11px; bottom: 11px; }
.urgent-badge { position: absolute; top: 11px; right: 11px; border-radius: 5px; padding: 6px 9px; background: #A84E31; color: #fff; font-size: 11px; font-weight: 800; box-shadow: 0 2px 8px rgba(70, 40, 20, .15); }
.skill-badge { border-radius: 4px; padding: 4px 7px; background: #F5EFE6; color: #8B664B; font-size: 11px; white-space: nowrap; }
.batch-key-hint { color: var(--ink-faint); font-size: 11px; white-space: nowrap; }
.search-card .seller-avatar { background: #F3E4D8; color: #9A5C3E; }

.empty-state { display: flex; flex-direction: column; align-items: center; padding: 58px 24px 34px; border: 1px solid var(--border); border-radius: 12px; margin-top: 22px; text-align: center; background: #fff; }
.empty-state-icon { display: grid; place-items: center; width: 76px; height: 76px; border-radius: 50%; background: #FBF0EC; color: #C96442; }
.empty-state h3 { margin: 20px 0 8px; font-size: 19px; letter-spacing: -.3px; }
.empty-state p { max-width: 480px; margin: 0; color: var(--ink-muted); font-size: 13px; line-height: 1.7; }
.clear-empty-button { display: inline-flex; align-items: center; gap: 6px; margin-top: 20px; border: 0; border-radius: 7px; padding: 10px 15px; background: #C96442; color: #fff; font-size: 12px; font-weight: 750; }
.clear-empty-button:hover { background: #B25435; }
.recommend-block { width: 100%; margin-top: 34px; padding-top: 24px; border-top: 1px solid var(--border); text-align: left; }
.recommend-title { display: flex; align-items: center; gap: 6px; margin-bottom: 12px; color: var(--ink-secondary); font-size: 13px; font-weight: 800; }
.recommend-title svg { color: #C96442; }
.recommend-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 11px; }
.recommend-card { position: relative; display: flex; align-items: center; gap: 11px; min-width: 0; padding: 9px; border: 1px solid var(--border); border-radius: 9px; cursor: pointer; transition: border-color .16s, background .16s; }
.recommend-card:hover { border-color: #D9B19F; background: #FDF8F4; }
.recommend-cover { display: grid; place-items: center; width: 67px; height: 62px; flex: none; overflow: hidden; border-radius: 6px; background: #F4F0E8; color: #C5A58F; }
.recommend-cover img { width: 100%; height: 100%; object-fit: cover; }
.recommend-info { display: flex; flex-direction: column; min-width: 0; gap: 3px; }
.recommend-info strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 12px; }
.recommend-info small { color: var(--ink-muted); font-size: 11px; }
.recommend-price { color: #C96442; font-size: 14px; font-weight: 800; }
.recommend-batch { position: absolute; right: 7px; top: 7px; padding: 4px 6px; font-size: 10px; }

.pagination { display: flex; align-items: center; justify-content: center; flex-wrap: wrap; gap: 6px; margin-top: 35px; }
.pagination button { display: inline-flex; align-items: center; justify-content: center; gap: 3px; min-width: 32px; height: 32px; padding: 0 10px; border: 1px solid var(--border); border-radius: 6px; background: #fff; color: var(--ink-secondary); font-size: 12px; }
.pagination button:hover:not(:disabled) { border-color: #D9B19F; color: #B25435; }
.pagination button:disabled { opacity: .42; cursor: not-allowed; }
.pagination button.page-number { padding: 0 7px; }
.pagination button.page-number.active { border-color: #C96442; background: #C96442; color: #fff; }
.page-ellipsis { padding: 0 2px; color: var(--ink-faint); }

@media (max-width: 1080px) {
  .search-head { align-items: flex-start; flex-direction: column; }
  .search-form { flex-basis: auto; width: 100%; }
  .search-layout { grid-template-columns: 228px minmax(0, 1fr); gap: 22px; }
  .recommend-grid { grid-template-columns: 1fr; }
}

@media (max-width: 760px) {
  .container-wide.page-search { width: calc(100% - 32px); padding-top: 16px; }
  .search-layout { grid-template-columns: 1fr; }
  .filter-panel { position: static; max-height: none; }
  .results-toolbar { align-items: flex-start; flex-direction: column; }
  .recommend-grid { grid-template-columns: 1fr; }
}
</style>
