<script setup lang="ts">
import { ref } from 'vue'
import { Heart, MapPin, MessageCircle, ArrowLeftRight, BookOpen, Laptop, Package } from 'lucide-vue-next'
import { formatPrice } from '../lib/catalog'
import type { Listing } from '../data/items'

defineProps<{ item: Listing; favorite: boolean }>()
const emit = defineEmits<{ open: [id: string]; favorite: [id: string]; chat: [id: string] }>()
const imageFailed = ref(false)
</script>

<template>
  <article class="product-card" @click="emit('open', item.id)" tabindex="0" role="button" :aria-label="`查看 ${item.title} 详情`" @keydown.enter="emit('open', item.id)">
    <div class="product-photo" :style="{ backgroundColor: item.imageTint }">
      <img v-if="item.image && !imageFailed" :src="item.image" :alt="item.title" loading="lazy" @error="imageFailed = true" />
      <div v-else class="product-photo-fallback"><Laptop v-if="item.category === '数码电子'" :size="66" /><BookOpen v-else-if="item.category === '教材资料'" :size="66" /><Package v-else :size="66" /></div>
      <span class="image-mode-tag" :class="item.mode === '低价转让' ? 'sell' : 'swap'"><ArrowLeftRight v-if="item.mode !== '低价转让'" :size="13" />{{ item.mode }}</span>
      <button class="floating-heart" type="button" :aria-label="favorite ? '取消收藏' : '加入收藏'" @click.stop="emit('favorite', item.id)"><Heart :size="19" :fill="favorite ? '#2563eb' : 'none'" :color="favorite ? '#2563eb' : '#536174'" /></button>
    </div>
    <div class="product-body">
      <h3 class="product-name">{{ item.title }}</h3>
      <div class="product-details"><span>{{ item.condition }}</span><span class="dot-separator">·</span><span><MapPin :size="12" />{{ item.campus }}</span></div>
      <div class="price-row">
        <strong class="product-price"><span class="yen">¥</span>{{ item.price.toLocaleString('zh-CN') }}</strong>
        <span v-if="item.originalPrice" class="original-price">原价 {{ formatPrice(item.originalPrice) }}</span>
      </div>
      <div class="product-footer">
        <span class="seller-info"><span class="seller-avatar" :style="{ backgroundColor: item.sellerColor }">{{ item.seller.slice(0, 1) }}</span><span>{{ item.seller }}</span></span>
        <button class="message-quick" type="button" @click.stop="emit('chat', item.id)"><MessageCircle :size="15" /> 私信</button>
      </div>
    </div>
  </article>
</template>
