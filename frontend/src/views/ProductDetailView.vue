<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  AlertTriangle, ArrowLeft, ArrowLeftRight, BadgeCheck, BookOpen, CalendarDays, CheckCircle2,
  ChevronRight, Clock3, Heart, Loader2, MapPin, MessageCircle, Package, ShieldCheck, Star, Tags,
} from 'lucide-vue-next'
import { formatPrice } from '../lib/catalog'
import type { Listing } from '../data/items'
import { ApiError } from '../api/http'
import {
  fetchItemDetail, firstImage, formatDateTime, isUrgentActive, itemStatusLabel, ITEM_STATUS,
  type ItemDetailVO,
} from '../api/item'
import ItemReportForm from '../components/ItemReportForm.vue'
import { useAuthStore } from '../stores/auth'

/**
 * 页面 04「物品详情」：数据源为 B07 {@code GET /api/item/detail}（{@code ItemDetailVO}）。
 *
 * <p>{@code fallback} 仅用于「广场仍是 mock 数据」期间的过渡：路由 id 不是数字（mock 的
 * {@code ipad} / {@code headphone} 之类）时自然不会去调 B07，直接渲染传入的 mock 卡片，
 * 避免对每个 mock 物品都发一次必然失败的请求。等模块（八）把广场切到真实检索接口后，
 * 这个 prop 可以直接删掉，其余代码不用动。
 */
const props = defineProps<{ itemId: string; fallback?: Listing | null; favorite: boolean }>()
const emit = defineEmits<{ back: []; favorite: [id: string]; chat: [id: string]; exchange: [id: string] }>()

const detail = ref<ItemDetailVO | null>(null)
const loading = ref(false)
const loadError = ref('')
const imageFailed = ref(false)
const photoIndex = ref(0)

const auth = useAuthStore()
/** 只有纯数字 id 才是后端主键；mock 的字符串 id 直接走 fallback。 */
const numericId = computed(() => (/^\d+$/.test(props.itemId) ? Number(props.itemId) : null))
const reportItemId = computed(() => auth.isVerifiedStudent && numericId.value && numericId.value > 0 && numericId.value <= 2147483647 ? numericId.value : null)

async function load() {
  loadError.value = ''
  detail.value = null
  if (numericId.value == null) return
  loading.value = true
  try {
    detail.value = await fetchItemDetail(numericId.value)
  } catch (cause) {
    loadError.value = cause instanceof ApiError || cause instanceof Error ? cause.message : '详情加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

watch(() => props.itemId, () => {
  photoIndex.value = 0
  imageFailed.value = false
  void load()
}, { immediate: true })

/** 后端 VO 与 mock 卡片的统一展示模型，模板只认这一个。 */
interface DetailView {
  id: string
  title: string
  category: string
  subcategory: string
  campus: string
  condition: string
  modeLabel: string
  modeHint: string
  pricePrimary: string
  priceOriginal: string | null
  sellerName: string
  creditText: string
  description: string
  wish: string
  photos: string[]
  imageTint: string
  timeText: string
  handoffPoint: string
  pickupText: string
  urgentText: string | null
  batchText: string | null
  statusText: string | null
  lockText: string | null
  allowSkill: boolean
  mine: boolean
}

const view = computed<DetailView | null>(() => {
  const data = detail.value
  if (data) {
    const consign = data.tradeMode === 'consign'
    const price = Number(data.price ?? 0)
    const pickupFrom = formatDateTime(data.pickupFrom)
    const pickupUntil = formatDateTime(data.pickupUntil)
    return {
      id: String(data.id),
      title: data.title,
      category: data.categoryName ?? '未分类',
      subcategory: consign ? '寄售转让' : '以物易物',
      campus: data.campus ?? '未填校区',
      condition: data.conditionLevel ?? '成色未填',
      modeLabel: consign ? '低价转让 · 寄售' : (data.allowSkill === 1 ? '支持换物 · 也接受技能' : '换物优先'),
      modeHint: data.expectItem || '可以直接私信沟通你希望的交换方式',
      pricePrimary: consign || price > 0 ? formatPrice(price) : '以物易物',
      priceOriginal: null,
      sellerName: data.ownerName ?? '校园用户',
      creditText: `诚信分 ${data.ownerCredit ?? '—'}`,
      description: data.description || '发布者没有填写更多描述。',
      wish: data.expectItem ?? '',
      photos: [firstImage(data.images, data.coverUrl)].filter(photo => !!photo),
      imageTint: '#eef4fc',
      timeText: `${formatDateTime(data.createTime)}发布`.replace(/^发布$/, '刚刚发布'),
      handoffPoint: data.tradePlace ?? '',
      pickupText: pickupFrom && pickupUntil ? `${pickupFrom} ~ ${pickupUntil}` : (pickupFrom || pickupUntil),
      urgentText: data.listingKind === 'wanted' && isUrgentActive(data.urgentUntil)
        ? `加急至 ${formatDateTime(data.urgentUntil)}` : null,
      batchText: data.batchKey
        ? `同批第 ${data.batchPos ?? 1} 件 · 同批在售余量 ${data.batchRemaining ?? 0} 件` : null,
      statusText: data.status === ITEM_STATUS.onSale ? null : `当前状态：${itemStatusLabel(data.status)}`,
      lockText: data.lockKind ? '该物品已被流转单占用，暂不可编辑或下架' : null,
      allowSkill: data.allowSkill === 1,
      mine: data.mine === true,
    }
  }

  const fallback = props.fallback
  if (!fallback) return null
  return {
    id: fallback.id,
    title: fallback.title,
    category: fallback.category,
    subcategory: fallback.subcategory,
    campus: fallback.campus,
    condition: fallback.condition,
    modeLabel: fallback.mode,
    modeHint: fallback.wish || '可以直接私信沟通你希望的交换方式',
    pricePrimary: formatPrice(fallback.price),
    priceOriginal: fallback.originalPrice ? `原价 ${formatPrice(fallback.originalPrice)}` : null,
    sellerName: fallback.seller,
    creditText: '校园身份核验',
    description: fallback.description,
    wish: fallback.wish ?? '',
    photos: (fallback.images?.length ? fallback.images : [fallback.image]).filter(photo => !!photo),
    imageTint: fallback.imageTint,
    timeText: `${fallback.time}发布`,
    handoffPoint: fallback.handoffPoint ?? '',
    pickupText: fallback.availableTime ?? '',
    urgentText: fallback.urgent ? '加急中' : null,
    batchText: fallback.batchId ? `批次 ${fallback.batchId}` : null,
    statusText: null,
    lockText: null,
    allowSkill: fallback.mode === '技能换物' || fallback.mode === '支持换物',
    mine: false,
  }
})

const photos = computed(() => view.value?.photos ?? [])
const shownPhoto = computed(() => photos.value[photoIndex.value] ?? photos.value[0] ?? '')
const notFound = computed(() => !loading.value && !view.value)
</script>

<template>
  <div class="container-wide detail-page">
    <div class="detail-breadcrumb"><button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回闲置广场</button><ChevronRight :size="14" /><span>{{ view?.category ?? '商品详情' }}</span><ChevronRight :size="14" /><span class="current">{{ view?.title || '未找到物品' }}</span></div>

    <div v-if="loading" class="detail-not-found"><Loader2 :size="44" /><h2>正在读取物品详情…</h2><p>数据来自 B07 接口。</p></div>

    <div v-else-if="notFound" class="detail-not-found">
      <Package :size="48" />
      <h2>这件物品暂时找不到了</h2>
      <p>{{ loadError || '可能已经下架，回闲置广场看看其他好物吧。' }}</p>
      <button class="btn-blue" @click="emit('back')">返回闲置广场</button>
    </div>

    <template v-else-if="view">
      <div v-if="loadError" class="detail-status-note warn" role="alert"><AlertTriangle :size="16" /> {{ loadError }}</div>
      <div v-if="view.statusText" class="detail-status-note" role="status"><AlertTriangle :size="16" /> {{ view.statusText }}<span v-if="view.mine">（这是你发布的物品，仅本人与管理员可见）</span></div>

      <div class="detail-grid">
        <div class="detail-gallery">
          <div class="detail-image" :style="{ background: view.imageTint }">
            <img v-if="shownPhoto && !imageFailed" :src="shownPhoto" :alt="`${view.title} · 图片 ${photoIndex + 1}`" @error="imageFailed = true" />
            <span v-else class="detail-image-fallback"><Package :size="96" /></span>
            <span class="gallery-tag">{{ photos.length ? `${photoIndex + 1} / ${photos.length}` : '暂无图片' }} · 图片预览</span>
          </div>
          <div class="detail-thumbnails">
            <div class="detail-thumbnail-list">
              <button v-for="(photo, index) in photos" :key="index" type="button" :class="{ active: photoIndex === index }" :aria-label="`查看第 ${index + 1} 张图片`" @click="photoIndex = index; imageFailed = false"><img :src="photo" :alt="`缩略图 ${index + 1}`" /></button>
            </div>
            <span class="gallery-hint"><ShieldCheck :size="16" /> 校内面交请核对实物品相</span>
          </div>
        </div>
        <div class="detail-sidebar"><div class="detail-labels"><span class="detail-verified"><BadgeCheck :size="15" /> 校园用户发布</span><span class="detail-time"><Clock3 :size="14" /> {{ view.timeText }}</span></div><h1>{{ view.title }}</h1><div class="detail-badges"><span>{{ view.condition }}</span><span>{{ view.subcategory }}</span><span><MapPin :size="13" />{{ view.campus }}</span><span v-if="view.allowSkill" class="skill-swap-badge">技能换物</span><span v-if="view.urgentText" class="urgent-badge">{{ view.urgentText }}</span></div><div class="detail-price-box"><span class="detail-price-label">参考价</span><div class="detail-price-line"><strong class="detail-price-primary">{{ view.pricePrimary }}</strong><small v-if="view.priceOriginal">{{ view.priceOriginal }}</small></div><p>校内当面交接 · 平台不收款、不收手续费</p></div><div class="detail-mode"><span class="detail-mode-icon"><ArrowLeftRight :size="20" /></span><span><strong>{{ view.modeLabel }}</strong><small>{{ view.modeHint }}</small></span></div><div class="detail-seller"><span class="seller-large-avatar" :style="{ backgroundColor: '#d6e5fb' }">{{ view.sellerName.slice(0,1) }}</span><span><strong>{{ view.sellerName }} <BadgeCheck :size="15" /></strong><small>校园身份核验 · {{ view.creditText }}</small></span><span class="seller-reputation"><Star :size="14" fill="#e0a43c" color="#e0a43c" /> {{ view.creditText }}</span></div><div class="detail-cta"><button class="btn-blue" type="button" @click="emit('chat', view.id)"><MessageCircle :size="19" /> 私信卖家</button><button class="btn-outline-blue" type="button" @click="emit('exchange', view.id)"><ArrowLeftRight :size="19" /> 发起换物</button><button class="detail-favorite" type="button" :title="favorite ? '取消收藏' : '收藏物品'" @click="emit('favorite', view.id)"><Heart :size="20" :fill="favorite ? '#2463eb' : 'none'" /></button></div><div class="detail-safety"><ShieldCheck :size="17" /> 请勿提前转账。确认报价后可在平台内预约面交。</div></div>
      </div>

      <div v-if="view.handoffPoint || view.pickupText || view.batchText" class="detail-handoff-note">
        <strong>发布者建议面交</strong>
        <span v-if="view.handoffPoint"><MapPin :size="15" /> {{ view.handoffPoint }}</span>
        <span v-if="view.pickupText"><Clock3 :size="15" /> {{ view.pickupText }}</span>
        <span v-if="view.batchText">{{ view.batchText }}</span>
      </div>

      <div v-if="view.lockText" class="detail-status-note warn"><AlertTriangle :size="16" /> {{ view.lockText }}</div>

      <div class="detail-below"><div class="detail-description"><h2>物品详情</h2><div class="detail-desc-chips"><span><Tags :size="16" /> {{ view.category }} · {{ view.subcategory }}</span><span><MapPin :size="16" /> {{ view.campus }}</span><span><CheckCircle2 :size="16" /> {{ view.condition }}</span></div><p>{{ view.description }}</p><h3>交换偏好</h3><div class="wish-box"><ArrowLeftRight :size="19" /><span>{{ view.wish || '支持私信议价，具体交换方式与卖家商议。' }}</span></div><h3>面交建议</h3><p>建议在图书馆、教学楼入口等校内公共区域预约面交，确认外观、配件和功能后再完成核销。</p></div><aside class="flow-explain"><h2>Campus Loop 安心流转</h2><div class="flow-step"><span><MessageCircle :size="18" /></span><div><strong>聊聊与报价</strong><p>发私信，提出价格或换物意向</p></div></div><div class="flow-step"><span><CalendarDays :size="18" /></span><div><strong>确认后预约面交</strong><p>达成一致，约定校园交接地点</p></div></div><div class="flow-step"><span><BadgeCheck :size="18" /></span><div><strong>现场核验并完成</strong><p>扫码核销后，双方可进行评价</p></div></div><div class="flow-rule"><BookOpen :size="16" /> 正式流转单以双方确认的条件为准</div></aside></div>
    </template>
    <ItemReportForm v-if="reportItemId" :key="reportItemId" :item-id="reportItemId" />
  </div>
</template>

<style scoped>
/* 16:9 相册：pages.css 里是固定 height，这里用 scoped 覆盖为等比 */
.detail-image { aspect-ratio: 16 / 9; height: auto; }
.detail-image img { width: 100%; height: 100%; object-fit: cover; }

/* 参考价统一用设计令牌里的蓝 #3B668E */
.detail-price-primary { color: var(--blue); }

/* 技能换物徽标：设计令牌里的紫 #6E5590 */
.detail-badges .skill-swap-badge {
  color: var(--purple);
  background: var(--purple-soft);
  border: 1px solid var(--purple-border);
  font-weight: 700;
}
.detail-badges .urgent-badge {
  color: var(--red);
  background: var(--red-soft);
  border: 1px solid var(--red-border);
  font-weight: 700;
}

.detail-status-note {
  display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
  margin: 0 0 16px; padding: 11px 14px; font-size: 13px;
  background: var(--amber-soft); border: 1px solid var(--amber-border);
  color: var(--amber); border-radius: var(--radius-sm);
}
.detail-status-note.warn { background: var(--red-soft); border-color: var(--red-border); color: var(--red); }
.detail-thumbnail-list button.active { border-color: var(--blue); }
</style>
