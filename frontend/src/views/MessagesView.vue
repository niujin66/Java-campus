<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ArrowLeft, ArrowLeftRight, BadgeCheck, ChevronRight, MessageCircle, Search, Send, ShieldCheck, Tag } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import { formatPrice } from '../lib/catalog'
import { conversations, ensureConversation, type MessageLine } from '../lib/messages'

const props = defineProps<{
  items: Listing[]
  initialItemId: string | null
}>()
const emit = defineEmits<{
  back: []
  detail: [itemId: string]
  toast: [text: string]
}>()

const activeThreadId = ref(conversations[0]?.id ?? '')
const search = ref('')
const onlyUnread = ref(false)
const draft = ref('')
const offerInput = ref('')
const showOffer = ref(false)
const historyEnd = ref<HTMLElement | null>(null)

const listed = computed(() => conversations.filter(thread => {
  const item = props.items.find(value => value.id === thread.itemId)
  const matches = `${thread.seller} ${item?.title ?? ''}`.toLowerCase().includes(search.value.trim().toLowerCase())
  return matches && (!onlyUnread.value || thread.unread > 0)
}))
const activeThread = computed(() => conversations.find(thread => thread.id === activeThreadId.value) ?? null)
const activeItem = computed(() => props.items.find(item => item.id === activeThread.value?.itemId) ?? null)

function selectThread(id: string) {
  activeThreadId.value = id
  const thread = conversations.find(value => value.id === id)
  if (thread) thread.unread = 0
  showOffer.value = false
  offerInput.value = ''
  draft.value = ''
}

watch(() => props.initialItemId, id => {
  if (!id) {
    if (conversations[0]) selectThread(conversations[0].id)
    return
  }
  const item = props.items.find(value => value.id === id)
  if (item) selectThread(ensureConversation(item).id)
}, { immediate: true })

async function append(text: string) {
  const content = text.trim()
  if (!content || !activeThread.value) return
  const line: MessageLine = { id: `local-${Date.now()}-${activeThread.value.messages.length}`, sender: 'me', text: content, time: '刚刚' }
  activeThread.value.messages.push(line)
  activeThread.value.updated = '刚刚'
  activeThread.value.unread = 0
  draft.value = ''
  await nextTick()
  historyEnd.value?.scrollIntoView({ behavior: 'smooth', block: 'end' })
}

function sendOffer() {
  const amount = Number(offerInput.value)
  if (!Number.isFinite(amount) || amount <= 0) {
    emit('toast', '请输入有效的报价金额')
    return
  }
  void append(`我想出价 ${formatPrice(amount)}，可以进一步确认物品情况吗？`)
  offerInput.value = ''
  showOffer.value = false
  emit('toast', '报价已加入当前演示会话')
}

function startExchange() {
  void append('你好，我想讨论以物换物的可能性，可以说说你的交换意向吗？')
  emit('toast', '换物意向已加入当前演示会话')
}

function sendOnEnter(event: KeyboardEvent) {
  if (event.shiftKey || event.isComposing) return
  event.preventDefault()
  void append(draft.value)
}
</script>

<template>
  <div class="container-wide messages-page">
    <div class="messages-page-top">
      <div class="messages-title-line"><h1>站内私信</h1><span class="messages-demo-label">课程项目演示 · 消息暂不保存</span></div>
      <button type="button" class="messages-back" @click="emit('back')"><ArrowLeft :size="17" /> 返回闲置广场</button>
    </div>

    <div class="messages-workspace">
      <aside class="messages-list" aria-label="会话列表">
        <div class="messages-list-head"><strong>全部会话</strong><span>{{ conversations.length }}</span></div>
        <label class="messages-search"><Search :size="17" /><input v-model="search" placeholder="搜索联系人或物品" /></label>
        <div class="messages-list-tabs"><button :class="{ active: !onlyUnread }" @click="onlyUnread = false">全部</button><button :class="{ active: onlyUnread }" @click="onlyUnread = true">未读消息</button></div>
        <div v-if="listed.length" class="messages-threads">
          <button v-for="thread in listed" :key="thread.id" class="message-thread" :class="{ selected: activeThreadId === thread.id }" @click="selectThread(thread.id)">
            <span class="thread-avatar">{{ thread.seller.slice(0,1) }}</span>
            <span class="thread-main"><span class="thread-first"><strong>{{ thread.seller }}</strong><small>{{ thread.updated }}</small></span><span class="thread-subject">{{ items.find(item => item.id === thread.itemId)?.title ?? '校园闲置' }}</span><span class="thread-preview">{{ thread.messages[thread.messages.length-1]?.text }}</span></span>
            <span v-if="thread.unread" class="thread-unread">{{ thread.unread }}</span>
          </button>
        </div>
        <div v-else class="messages-list-empty">暂无符合条件的会话</div>
        <p class="messages-list-note"><ShieldCheck :size="15" /> 请在校内公共地点约定交接，不要提前转账。</p>
      </aside>

      <section v-if="activeThread" class="message-dialog" aria-label="当前会话">
        <header class="message-dialog-head"><div class="message-peer"><span class="thread-avatar large">{{ activeThread.seller.slice(0,1) }}</span><div><strong>{{ activeThread.seller }}</strong><span><BadgeCheck :size="14" /> 校园认证用户</span></div></div><button v-if="activeItem" type="button" class="message-product-shortcut" @click="emit('detail', activeItem.id)"><span>{{ activeItem.title }}</span><strong>{{ formatPrice(activeItem.price) }}</strong><ChevronRight :size="17" /></button></header>
        <div class="message-history"><p class="message-history-date">会话记录</p><div v-for="line in activeThread.messages" :key="line.id" class="message-line" :class="line.sender"><span v-if="line.sender === 'them'" class="message-mini-avatar">{{ activeThread.seller.slice(0,1) }}</span><div class="message-text"><p>{{ line.text }}</p><small v-if="line.time">{{ line.time }}</small></div><span v-if="line.sender === 'me'" class="message-mini-avatar own">瑞</span></div><div ref="historyEnd" /></div>
        <div class="message-compose">
          <div v-if="showOffer" class="message-offer-form"><label for="offer-price">报价金额</label><span>¥</span><input id="offer-price" v-model="offerInput" type="number" min="1" placeholder="输入报价" @keyup.enter="sendOffer" /><button class="btn-blue" type="button" @click="sendOffer">确认报价</button><button class="btn-outline-blue" type="button" @click="showOffer = false">取消</button></div>
          <div class="message-compose-tools"><button type="button" @click="showOffer = !showOffer"><Tag :size="16" /> 提出报价</button><button type="button" @click="startExchange"><ArrowLeftRight :size="17" /> 讨论换物</button><span>Enter 发送，Shift + Enter 换行</span></div>
          <div class="message-input-row"><textarea v-model="draft" rows="2" placeholder="输入消息，咨询品相、价格或面交方式..." aria-label="输入私信" @keydown.enter="sendOnEnter" /><button class="btn-blue" type="button" :disabled="!draft.trim()" @click="append(draft)"><Send :size="17" /> 发送</button></div>
        </div>
      </section>
      <div v-else class="messages-empty-state"><MessageCircle :size="40" /><h2>暂无会话</h2><p>从商品详情页选择“私信卖家”，即可在此开始交流。</p><button type="button" class="btn-blue" @click="emit('back')">返回闲置广场</button></div>
    </div>
  </div>
</template>
