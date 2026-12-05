<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ArrowLeft, ArrowLeftRight, BadgeCheck, BookOpen, ChevronRight, Clock3, Heart, MapPin, MessageCircle, ShieldCheck, Star, Tags, CheckCircle2, Package, CalendarDays } from 'lucide-vue-next'
import { formatPrice } from '../lib/catalog'
import type { Listing } from '../data/items'
import ItemReportForm from '../components/ItemReportForm.vue'
import { useAuthStore } from '../stores/auth'

const props = defineProps<{ item: Listing | null; itemId: string; favorite: boolean }>()
const auth = useAuthStore()
const reportItemId = computed(() => auth.isVerifiedStudent && /^[1-9]\d{0,9}$/.test(props.itemId)
  && Number(props.itemId) <= 2147483647 ? Number(props.itemId) : null)
const emit = defineEmits<{ back: []; favorite: [id: string]; chat: [id: string]; exchange: [id: string] }>()
const imageFailed = ref(false)
const photoIndex = ref(0)
const photos = computed(() => props.item?.images?.length ? props.item.images : props.item?.image ? [props.item.image] : [])
const shownPhoto = computed(() => photos.value[photoIndex.value] ?? photos.value[0] ?? '')
watch(() => props.item?.id, () => { photoIndex.value = 0; imageFailed.value = false })
</script>

<template>
  <div class="container-wide detail-page">
    <div class="detail-breadcrumb"><button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回闲置广场</button><ChevronRight :size="14" /><span>{{ item?.category ?? '商品详情' }}</span><ChevronRight :size="14" /><span class="current">{{ item?.title || '未找到物品' }}</span></div>
    <div v-if="!item && !reportItemId" class="detail-not-found"><Package :size="48" /><h2>这件物品暂时找不到了</h2><p>可能已经下架，回闲置广场看看其他好物吧。</p><button class="btn-blue" @click="emit('back')">返回闲置广场</button></div>
    <template v-if="item">
      <div class="detail-grid">
        <div class="detail-gallery">
          <div class="detail-image" :style="{ background: item.imageTint }">
            <img v-if="shownPhoto && !imageFailed" :src="shownPhoto" :alt="`${item.title} · 图片 ${photoIndex + 1}`" @error="imageFailed = true" />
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
        <div class="detail-sidebar"><div class="detail-labels"><span class="detail-verified"><BadgeCheck :size="15" /> 校园用户发布</span><span class="detail-time"><Clock3 :size="14" /> {{ item.time }}发布</span></div><h1>{{ item.title }}</h1><div class="detail-badges"><span>{{ item.condition }}</span><span>{{ item.subcategory }}</span><span><MapPin :size="13" />{{ item.campus }}</span></div><div class="detail-price-box"><span class="detail-price-label">参考转让价</span><div class="detail-price-line"><strong>{{ formatPrice(item.price) }}</strong><small v-if="item.originalPrice">原价 {{ formatPrice(item.originalPrice) }}</small></div><p>校内当面交接 · 平台不收款、不收手续费</p></div><div class="detail-mode"><span class="detail-mode-icon"><ArrowLeftRight :size="20" /></span><span><strong>{{ item.mode }}</strong><small>{{ item.wish || '可以直接私信沟通你希望的交换方式' }}</small></span></div><div class="detail-seller"><span class="seller-large-avatar" :style="{ backgroundColor: item.sellerColor }">{{ item.seller.slice(0,1) }}</span><span><strong>{{ item.seller }} <BadgeCheck :size="15" /></strong><small>校园身份核验 · 诚信分 820</small></span><span class="seller-reputation"><Star :size="14" fill="#e0a43c" color="#e0a43c" /> 4.9</span></div><div class="detail-cta"><button class="btn-blue" type="button" @click="emit('chat', item.id)"><MessageCircle :size="19" /> 私信卖家</button><button class="btn-outline-blue" type="button" @click="emit('exchange', item.id)"><ArrowLeftRight :size="19" /> 发起换物</button><button class="detail-favorite" type="button" :title="favorite ? '取消收藏' : '收藏物品'" @click="emit('favorite', item.id)"><Heart :size="20" :fill="favorite ? '#2463eb' : 'none'" /></button></div><div class="detail-safety"><ShieldCheck :size="17" /> 请勿提前转账。确认报价后可在平台内预约面交。</div></div>
      </div>
      <div v-if="item.handoffPoint || item.availableTime" class="detail-handoff-note">
        <strong>发布者建议面交</strong>
        <span v-if="item.handoffPoint"><MapPin :size="15" /> {{ item.handoffPoint }}</span>
        <span v-if="item.availableTime"><Clock3 :size="15" /> {{ item.availableTime }}</span>
      </div>
      <div class="detail-below"><div class="detail-description"><h2>物品详情</h2><div class="detail-desc-chips"><span><Tags :size="16" /> {{ item.category }} · {{ item.subcategory }}</span><span><MapPin :size="16" /> {{ item.campus }}</span><span><CheckCircle2 :size="16" /> {{ item.condition }}</span></div><p>{{ item.description }}</p><h3>交换偏好</h3><div class="wish-box"><ArrowLeftRight :size="19" /><span>{{ item.wish || '支持私信议价，具体交换方式与卖家商议。' }}</span></div><h3>面交建议</h3><p>建议在图书馆、教学楼入口等校内公共区域预约面交，确认外观、配件和功能后再完成核销。</p></div><aside class="flow-explain"><h2>Campus Loop 安心流转</h2><div class="flow-step"><span><MessageCircle :size="18" /></span><div><strong>聊聊与报价</strong><p>发私信，提出价格或换物意向</p></div></div><div class="flow-step"><span><CalendarDays :size="18" /></span><div><strong>确认后预约面交</strong><p>达成一致，约定校园交接地点</p></div></div><div class="flow-step"><span><BadgeCheck :size="18" /></span><div><strong>现场核验并完成</strong><p>扫码核销后，双方可进行评价</p></div></div><div class="flow-rule"><BookOpen :size="16" /> 正式流转单以双方确认的条件为准</div></aside></div>
    </template>
    <ItemReportForm v-if="reportItemId" :key="reportItemId" :item-id="reportItemId" />
  </div>
</template>
