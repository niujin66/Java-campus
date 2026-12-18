<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ArrowLeft, BadgeCheck, Bell, ChevronRight, Loader2, MessageCircle, RefreshCw, Search, Send, ShieldCheck, Tag } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import { formatPrice } from '../lib/catalog'
import {
  actConversation, fetchConversationDetail, fetchConversations, fetchNotifies, fetchUnreadCount,
  markAllNotifiesRead, markNotifyRead,
  NOTIFY_TYPE_LABELS,
  type ConversationItem, type MessageItem, type NotifyItem, type OrderSettlement,
} from '../api/notify'
import {
  applyLocalRead, applyLocalReadAll, canAcceptQuote, canOpenOrder, canQuote, canRejectQuote, canWithdrawQuote,
  CONVERSATION_UNREAD_HINT, conversationPreview, conversationSubtitle, conversationTitle, describeConversationError,
  describeQuote, formatMessageTime, hasMorePage, isRealItemId, matchesConversation, matchesNotify, mergeConversations,
  mergeNotifies, MESSAGE_MAX_LENGTH, newRequestKey, NO_REAL_ITEM_HINT, previewText, quoteStatus, toDisplayOrder,
  toRealItemId, unreadBadgeText,
} from '../lib/messages'
import { useAuthStore } from '../stores/auth'
import { respondSkillInvite } from '../api/skill'

/**
 * UI 15 独立消息与交易报价中心（B32～B34 / X04 / X08 / X09）。
 *
 * 数据来源：全部走后端 `/api/notify/*`（api/notify.ts），页面里不再有本地演示会话。
 * 两个诚实边界：
 * 1. 会话未读状态无法持久化（trade_message 没有已读列），未读角标只统计站内通知；
 * 2. 演示目录里的物品编号（如 ipad）不是后端物品编号，不能拿它建立真实会话（见 NO_REAL_ITEM_HINT）。
 */

const props = defineProps<{
  items: Listing[]
  initialItemId: string | null
}>()
const emit = defineEmits<{
  back: []
  detail: [itemId: string]
  toast: [text: string]
  unread: [count: number]
  openOrder: [orderId: number]
}>()

const auth = useAuthStore()
const meId = computed(() => auth.user?.userId ?? null)

type Scope = 'conversation' | 'notify'
const scope = ref<Scope>('conversation')

// ------------------------------------------------------------------ 会话（X08/X09）

const conversations = ref<ConversationItem[]>([])
const conversationPage = ref(1)
const conversationPages = ref(0)
const conversationLoading = ref(false)
const conversationError = ref<{ text: string; hint: string } | null>(null)
const search = ref('')
const activeConversationId = ref<number | null>(null)

const history = ref<MessageItem[]>([])
const historyPage = ref(1)
const historyPages = ref(0)
const historyLoading = ref(false)
const historyError = ref<{ text: string; hint: string } | null>(null)

const draft = ref('')
const sending = ref(false)
const showOffer = ref(false)
const offerSettlement = ref<OrderSettlement>('cash')
const offerPrice = ref('')
const offerItemId = ref('')
const offerTerms = ref('')
const offerDue = ref('')
const offerDelivery = ref('')

const activeConversation = computed(() =>
  conversations.value.find(item => item.conversationId === activeConversationId.value) ?? null)
const listedConversations = computed(() => conversations.value.filter(item => matchesConversation(item, search.value)))
const catalogItem = computed(() => {
  const conversation = activeConversation.value
  if (!conversation) return null
  return props.items.find(item => item.id === String(conversation.itemId)) ?? null
})
const displayHistory = computed(() => toDisplayOrder(history.value))
const currentQuote = computed(() => {
  const conversation = activeConversation.value
  if (!conversation || conversation.latestQuoteId === null) return null
  return history.value.find(item => item.messageId === conversation.latestQuoteId) ?? null
})
const openOrderId = computed(() => (canOpenOrder(activeConversation.value) ? activeConversation.value.orderId : null))
const pendingItemId = computed(() => toRealItemId(props.initialItemId))
const pendingItemHint = computed(() =>
  (props.initialItemId && !isRealItemId(props.initialItemId) ? NO_REAL_ITEM_HINT : ''))

async function loadConversations(reset = true) {
  if (conversationLoading.value) return
  conversationLoading.value = true
  conversationError.value = null
  try {
    const page = reset ? 1 : conversationPage.value + 1
    const result = await fetchConversations({ page, pageSize: 12 })
    conversations.value = reset ? result.list : mergeConversations(conversations.value, result.list)
    conversationPage.value = result.page || page
    conversationPages.value = result.pages || 0
    if (reset) {
      const target = pendingItemId.value !== null
        ? conversations.value.find(item => item.itemId === pendingItemId.value)
        : undefined
      const next = target ?? conversations.value[0]
      if (next) void selectConversation(next.conversationId, reset)
      else activeConversationId.value = null
    }
  } catch (error) {
    conversationError.value = describeConversationError(error)
    if (reset) conversations.value = []
    emit('toast', conversationError.value.text)
  } finally {
    conversationLoading.value = false
  }
}

async function selectConversation(conversationId: number, force = false) {
  if (!force && activeConversationId.value === conversationId) return
  activeConversationId.value = conversationId
  draft.value = ''
  showOffer.value = false
  await loadHistory(true)
}

async function loadHistory(reset = true) {
  const conversationId = activeConversationId.value
  if (conversationId === null || historyLoading.value) return
  historyLoading.value = true
  historyError.value = null
  try {
    const page = reset ? 1 : historyPage.value + 1
    const detail = await fetchConversationDetail(conversationId, { page, pageSize: 20 })
    history.value = reset ? detail.history.list : [...history.value, ...detail.history.list]
    historyPage.value = detail.history.page || page
    historyPages.value = detail.history.pages || 0
    const snapshot = detail.conversation
    conversations.value = conversations.value.map(item =>
      item.conversationId === snapshot.conversationId ? snapshot : item)
    if (!conversations.value.some(item => item.conversationId === snapshot.conversationId)) {
      conversations.value = [snapshot, ...conversations.value]
    }
  } catch (error) {
    historyError.value = describeConversationError(error)
    if (reset) history.value = []
    emit('toast', historyError.value.text)
  } finally {
    historyLoading.value = false
  }
}

async function refreshConversation() {
  const conversationId = activeConversationId.value
  if (conversationId === null) return
  await selectConversation(conversationId, true)
}

/** 发送文本：首次会话用 itemId 建/复用（uk_trade_thread），已有会话用 conversationId */
async function sendMessage() {
  const content = draft.value.trim()
  if (!content || sending.value) return
  if (content.length > MESSAGE_MAX_LENGTH) {
    emit('toast', `消息不能超过 ${MESSAGE_MAX_LENGTH} 字`)
    return
  }
  const conversationId = activeConversationId.value
  if (conversationId === null && pendingItemId.value === null) {
    emit('toast', '请先选择会话，或从物品详情页发起私信')
    return
  }
  sending.value = true
  try {
    const result = await actConversation({
      action: 'send',
      requestKey: newRequestKey('send'),
      ...(conversationId === null ? { itemId: pendingItemId.value! } : { conversationId }),
      content,
    })
    draft.value = ''
    if (conversationId === null) {
      // 首条消息刚建立会话：重新拉列表让它出现，再定位到它
      await loadConversations(true)
      activeConversationId.value = result.conversationId
      await loadHistory(true)
    } else {
      await refreshConversation()
    }
    emit('toast', '消息已发送')
  } catch (error) {
    emit('toast', describeConversationError(error).text)
  } finally {
    sending.value = false
  }
}

function offerValidationError(): string | null {
  if (offerSettlement.value === 'cash') {
    const amount = Number(offerPrice.value)
    if (!Number.isFinite(amount) || amount <= 0) return '现金报价必须大于 0'
    if (amount > 99999999.99) return '现金报价不能超过 99999999.99'
    return null
  }
  if (offerSettlement.value === 'goods') {
    if (!isRealItemId(offerItemId.value)) return '换物报价需要填写本人名下在售物品的后端编号'
    return null
  }
  if (!offerTerms.value.trim()) return '技能报价需要填写服务内容与交付约定'
  if (offerDue.value.trim() && !/^\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}(:\d{2})?$/.test(offerDue.value.trim())) {
    return '交付期限格式应为 yyyy-MM-dd HH:mm:ss'
  }
  return null
}

/** 提交结构化报价：expectedVersion 必须回传会话当前版本（后端 CAS 兜底） */
async function submitQuote() {
  const conversation = activeConversation.value
  if (!conversation || sending.value) return
  const invalid = offerValidationError()
  if (invalid) {
    emit('toast', invalid)
    return
  }
  sending.value = true
  try {
    await actConversation({
      action: 'quote',
      requestKey: newRequestKey('quote'),
      conversationId: conversation.conversationId,
      expectedVersion: conversation.version,
      settlement: offerSettlement.value,
      ...(offerSettlement.value === 'cash' ? { dealPrice: Number(offerPrice.value) } : {}),
      ...(offerSettlement.value === 'goods' ? { offerItemId: Number(offerItemId.value) } : {}),
      ...(offerSettlement.value === 'skill'
        ? {
            serviceTerms: offerTerms.value.trim(),
            ...(offerDue.value.trim() ? { serviceDue: offerDue.value.trim() } : {}),
            ...(offerDelivery.value.trim() ? { serviceDelivery: offerDelivery.value.trim() } : {}),
          }
        : {}),
    })
    offerPrice.value = ''
    offerTerms.value = ''
    offerDue.value = ''
    offerDelivery.value = ''
    showOffer.value = false
    await refreshConversation()
    emit('toast', '报价已提交，等待对方确认')
  } catch (error) {
    emit('toast', describeConversationError(error).text)
  } finally {
    sending.value = false
  }
}

async function runQuoteAction(action: 'accept' | 'reject' | 'withdraw', message: MessageItem) {
  const conversation = activeConversation.value
  if (!conversation || sending.value) return
  sending.value = true
  try {
    const result = await actConversation({
      action,
      requestKey: newRequestKey(action),
      conversationId: conversation.conversationId,
      expectedVersion: conversation.version,
      quoteId: message.messageId,
    })
    await refreshConversation()
    if (action === 'accept') {
      emit('toast', '已生成流转单，正在打开流转单详情')
      if (result.orderId !== null) emit('openOrder', result.orderId)
    } else if (action === 'reject') {
      emit('toast', '已拒绝该报价，可以继续沟通或等待新报价')
    } else {
      emit('toast', '已撤回本人报价')
    }
  } catch (error) {
    emit('toast', describeConversationError(error).text)
    await loadHistory(true)
  } finally {
    sending.value = false
  }
}

function sendOnEnter(event: KeyboardEvent) {
  if (event.shiftKey || event.isComposing) return
  event.preventDefault()
  void sendMessage()
}

// ------------------------------------------------------------------ 通知（B32/B33/B34/X04）

const notifies = ref<NotifyItem[]>([])
const notifyPage = ref(1)
const notifyPages = ref(0)
const notifyLoading = ref(false)
const notifyError = ref<{ text: string; hint: string } | null>(null)
const notifyFilter = ref<'all' | 'unread'>('all')
const notifyKeyword = ref('')
const activeNotifyId = ref<number | null>(null)
const unreadCount = ref(0)

const listedNotifies = computed(() => notifies.value.filter(item => matchesNotify(item, notifyKeyword.value)))
const activeNotify = computed(() => notifies.value.find(item => item.notifyId === activeNotifyId.value) ?? null)
const activeNotifyOrderId = computed(() => {
  const notify = activeNotify.value
  if (!notify || notify.notifyType !== 'order' || notify.refId === null) return null
  return notify.refId
})
const respondingInvite = ref(false)

async function handleInviteDecision(notify: NotifyItem, decision: 'accept' | 'decline') {
  if (respondingInvite.value) return
  respondingInvite.value = true
  try {
    const res = await respondSkillInvite(notify.notifyId, decision)
    const wasUnread = notify.isRead === 0
    notifies.value = notifies.value.map(item =>
      item.notifyId === notify.notifyId ? { ...item, decision: res.decision, isRead: 1 } : item)
    if (wasUnread) {
      syncUnread(Math.max(0, unreadCount.value - 1))
    }
    emit('toast', decision === 'accept' ? '已接受技能互换邀约，已通知对方' : '已婉拒该技能邀约')
  } catch (error) {
    emit('toast', describeConversationError(error).text)
  } finally {
    respondingInvite.value = false
  }
}

async function loadUnreadCount() {
  try {
    const result = await fetchUnreadCount()
    syncUnread(Number(result.unreadCount ?? 0))
  } catch {
    syncUnread(0)
  }
}

function syncUnread(count: number) {
  unreadCount.value = count
  emit('unread', count)
}

async function loadNotifies(reset = true) {
  if (notifyLoading.value) return
  notifyLoading.value = true
  notifyError.value = null
  try {
    const page = reset ? 1 : notifyPage.value + 1
    const result = await fetchNotifies({
      page,
      pageSize: 12,
      ...(notifyFilter.value === 'unread' ? { isRead: 0 as const } : {}),
    })
    notifies.value = reset ? result.list : mergeNotifies(notifies.value, result.list)
    notifyPage.value = result.page || page
    notifyPages.value = result.pages || 0
    if (reset) activeNotifyId.value = notifies.value[0]?.notifyId ?? null
  } catch (error) {
    notifyError.value = describeConversationError(error)
    if (reset) notifies.value = []
    emit('toast', notifyError.value.text)
  } finally {
    notifyLoading.value = false
  }
}

async function setNotifyFilter(filter: 'all' | 'unread') {
  if (notifyFilter.value === filter) return
  notifyFilter.value = filter
  await loadNotifies(true)
}

async function openNotify(notify: NotifyItem) {
  activeNotifyId.value = notify.notifyId
  if (notify.isRead === 1) return
  try {
    await markNotifyRead(notify.notifyId)
    notifies.value = applyLocalRead(notifies.value, notify.notifyId)
    syncUnread(Math.max(0, unreadCount.value - 1))
  } catch (error) {
    emit('toast', describeConversationError(error).text)
  }
}

async function readAllNotifies() {
  if (!unreadCount.value) return
  try {
    const result = await markAllNotifiesRead()
    notifies.value = applyLocalReadAll(notifies.value)
    await loadNotifies(true)
    await loadUnreadCount()
    emit('toast', `已将 ${result.updated} 条通知标为已读`)
  } catch (error) {
    emit('toast', describeConversationError(error).text)
  }
}

function openBoundOrder(orderId: number | null) {
  if (orderId === null) return
  emit('openOrder', orderId)
}

// ------------------------------------------------------------------ 面板切换与初始化

async function switchScope(next: Scope) {
  scope.value = next
  if (next === 'notify' && !notifies.value.length) await loadNotifies(true)
  if (next === 'conversation' && !conversations.value.length) await loadConversations(true)
}

onMounted(() => {
  void loadUnreadCount()
  void loadNotifies(true)
  void loadConversations(true)
})

watch(() => props.initialItemId, () => {
  if (!conversations.value.length) return
  const target = pendingItemId.value
  if (target === null) return
  const matched = conversations.value.find(item => item.itemId === target)
  if (matched) void selectConversation(matched.conversationId)
})

const historyHint = CONVERSATION_UNREAD_HINT
</script>

<template>
  <div class="container-wide messages-page">
    <div class="messages-page-top">
      <div class="messages-title-line">
        <h1>独立消息与交易报价中心</h1>
        <span class="messages-demo-label">会话 / 通知均来自后端 /api/notify，报价与协商版本由服务端判定</span>
      </div>
      <button type="button" class="messages-back" @click="emit('back')"><ArrowLeft :size="17" /> 返回闲置广场</button>
    </div>

    <div class="messages-workspace">
      <aside class="messages-list" aria-label="会话与通知列表">
        <div class="messages-list-head">
          <strong>{{ scope === 'conversation' ? '交易会话' : '站内通知' }}</strong>
          <span>{{ scope === 'conversation' ? listedConversations.length : listedNotifies.length }}</span>
        </div>
        <div class="messages-scope-tabs" role="tablist">
          <button type="button" role="tab" :aria-selected="scope === 'conversation'" :class="{ active: scope === 'conversation' }" @click="switchScope('conversation')">交易会话</button>
          <button type="button" role="tab" :aria-selected="scope === 'notify'" :class="{ active: scope === 'notify' }" @click="switchScope('notify')">站内通知<em v-if="unreadCount">{{ unreadBadgeText(unreadCount) }}</em></button>
        </div>

        <template v-if="scope === 'conversation'">
          <label class="messages-search"><Search :size="17" /><input v-model="search" placeholder="搜索联系人或物品" /></label>
          <p v-if="pendingItemHint" class="messages-inline-note">{{ pendingItemHint }}</p>
          <div v-if="conversationError" class="messages-list-empty">
            <span>{{ conversationError.text }}</span>
            <small v-if="conversationError.hint">{{ conversationError.hint }}</small>
            <button type="button" class="btn-outline-blue" @click="loadConversations(true)"><RefreshCw :size="15" /> 重新加载</button>
          </div>
          <div v-else-if="listedConversations.length" class="messages-threads">
            <button v-for="conversation in listedConversations" :key="conversation.conversationId" class="message-thread" :class="{ selected: activeConversationId === conversation.conversationId }" @click="selectConversation(conversation.conversationId)">
              <span class="thread-avatar">{{ conversationTitle(conversation).slice(0, 1) }}</span>
              <span class="thread-main">
                <span class="thread-first"><strong>{{ conversationTitle(conversation) }}</strong><small>{{ formatMessageTime(conversation.lastMessageTime) }}</small></span>
                <span class="thread-subject">{{ conversationSubtitle(conversation) }}</span>
                <span class="thread-preview">{{ conversationPreview(conversation) }}</span>
              </span>
              <span class="thread-version">V{{ conversation.version }}</span>
            </button>
          </div>
          <div v-else class="messages-list-empty">
            <Loader2 v-if="conversationLoading" :size="18" class="spin" />
            <span v-if="conversationLoading">正在加载会话…</span>
            <template v-else-if="pendingItemId !== null">
              <span>还没有与物品 #{{ pendingItemId }} 的会话。</span>
              <small>在右侧输入第一句话并发送，即会按 (物品, 发起方, 所有者) 唯一键建立会话。</small>
            </template>
            <span v-else>暂无交易会话。从物品详情页点击“私信卖家”即可开始。</span>
          </div>
          <button v-if="hasMorePage({ page: conversationPage, pages: conversationPages, total: 0 })" type="button" class="messages-more" :disabled="conversationLoading" @click="loadConversations(false)">加载更多会话</button>
          <p class="messages-list-note"><ShieldCheck :size="15" /> 请在校内公共地点约定交接，不要提前转账。</p>
        </template>

        <template v-else>
          <div class="messages-list-tabs">
            <button type="button" :class="{ active: notifyFilter === 'all' }" @click="setNotifyFilter('all')">全部</button>
            <button type="button" :class="{ active: notifyFilter === 'unread' }" @click="setNotifyFilter('unread')">仅未读</button>
            <button type="button" class="messages-read-all" :disabled="!unreadCount" @click="readAllNotifies">全部已读</button>
          </div>
          <label class="messages-search"><Search :size="17" /><input v-model="notifyKeyword" placeholder="搜索通知标题或内容" /></label>
          <div v-if="notifyError" class="messages-list-empty">
            <span>{{ notifyError.text }}</span>
            <button type="button" class="btn-outline-blue" @click="loadNotifies(true)"><RefreshCw :size="15" /> 重新加载</button>
          </div>
          <div v-else-if="listedNotifies.length" class="messages-threads">
            <button v-for="notify in listedNotifies" :key="notify.notifyId" class="notify-entry" :class="{ unread: notify.isRead === 0, selected: activeNotifyId === notify.notifyId }" @click="openNotify(notify)">
              <span class="notify-type">{{ NOTIFY_TYPE_LABELS[notify.notifyType] ?? '通知' }}</span>
              <strong>{{ notify.title }}</strong>
              <span class="notify-preview">{{ previewText(notify.content, 48) }}</span>
              <small>{{ formatMessageTime(notify.createTime) }}</small>
            </button>
          </div>
          <div v-else class="messages-list-empty">
            <Loader2 v-if="notifyLoading" :size="18" class="spin" />
            <span v-if="notifyLoading">正在加载通知…</span>
            <span v-else>{{ notifyFilter === 'unread' ? '没有未读通知，收件箱已清空。' : '收件箱暂时没有通知。' }}</span>
          </div>
          <button v-if="hasMorePage({ page: notifyPage, pages: notifyPages, total: 0 })" type="button" class="messages-more" :disabled="notifyLoading" @click="loadNotifies(false)">加载更多通知</button>
          <p class="messages-list-note"><Bell :size="15" /> 未读角标只统计站内通知（B34）；交易会话本身不记录已读状态。</p>
        </template>
      </aside>

      <section v-if="scope === 'conversation' && activeConversation" class="message-dialog" aria-label="当前会话">
        <header class="message-dialog-head">
          <div class="message-peer">
            <span class="thread-avatar large">{{ conversationTitle(activeConversation).slice(0, 1) }}</span>
            <div>
              <strong>{{ conversationTitle(activeConversation) }}</strong>
              <span><BadgeCheck :size="14" /> 协商版本 V{{ activeConversation.version }} · 会话 #{{ activeConversation.conversationId }}</span>
            </div>
          </div>
          <button v-if="catalogItem" type="button" class="message-product-shortcut" @click="emit('detail', catalogItem.id)">
            <span>{{ activeConversation.itemTitle || catalogItem.title }}</span>
            <strong>{{ formatPrice(activeConversation.itemPrice ?? catalogItem.price) }}</strong>
            <ChevronRight :size="17" />
          </button>
          <span v-else class="message-product-shortcut static">
            <span>{{ conversationSubtitle(activeConversation, '未关联物品标题') }}</span>
            <strong v-if="activeConversation.itemPrice !== null">{{ formatPrice(activeConversation.itemPrice) }}</strong>
          </span>
          <button v-if="openOrderId !== null" type="button" class="btn-outline-blue" @click="openBoundOrder(openOrderId)">查看流转单 {{ activeConversation.orderId }}</button>
        </header>

        <div class="message-history">
          <p class="message-history-date">{{ historyHint }}</p>
          <button v-if="hasMorePage({ page: historyPage, pages: historyPages, total: 0 })" type="button" class="messages-more" :disabled="historyLoading" @click="loadHistory(false)">加载更早的消息</button>
          <p v-if="historyError" class="messages-history-error">{{ historyError.text }}<small v-if="historyError.hint">{{ historyError.hint }}</small></p>
          <p v-else-if="historyLoading && !history.length" class="messages-history-error">正在加载会话记录…</p>
          <p v-else-if="!history.length" class="messages-history-error">还没有消息。发送第一句话即可开始协商。</p>
          <div v-for="line in displayHistory" :key="line.messageId" class="message-line" :class="line.senderId === meId ? 'me' : 'them'">
            <span v-if="line.senderId !== meId" class="message-mini-avatar">{{ conversationTitle(activeConversation).slice(0, 1) }}</span>
            <div class="message-text" :class="{ 'quote-card': line.kind === 'quote' }">
              <template v-if="line.kind === 'quote'">
                <div class="quote-head">
                  <Tag :size="15" />
                  <strong>{{ describeQuote(line) }}</strong>
                  <span class="quote-state" :class="quoteStatus(activeConversation, line, history)">
                    {{ quoteStatus(activeConversation, line, history) === 'current' ? '当前有效' : quoteStatus(activeConversation, line, history) === 'cleared' ? '已失效' : '已被新版本取代' }}
                  </span>
                </div>
                <p v-if="line.serviceTerms" class="quote-terms">{{ line.serviceTerms }}</p>
                <div v-if="canAcceptQuote(activeConversation, line, meId) || canWithdrawQuote(activeConversation, line, meId)" class="quote-actions">
                  <button v-if="canAcceptQuote(activeConversation, line, meId)" type="button" class="btn-blue" :disabled="sending" @click="runQuoteAction('accept', line)">接受报价</button>
                  <button v-if="canRejectQuote(activeConversation, line, meId)" type="button" class="btn-outline-blue" :disabled="sending" @click="runQuoteAction('reject', line)">拒绝报价</button>
                  <button v-if="canWithdrawQuote(activeConversation, line, meId)" type="button" class="btn-outline-blue" :disabled="sending" @click="runQuoteAction('withdraw', line)">撤回本人报价</button>
                </div>
              </template>
              <template v-else>
                <p>{{ line.content }}</p>
              </template>
              <small>{{ formatMessageTime(line.createTime) }}</small>
            </div>
            <span v-if="line.senderId === meId" class="message-mini-avatar own">我</span>
          </div>
        </div>

        <div class="message-compose">
          <div v-if="showOffer" class="message-offer-form">
            <label for="offer-settlement">报价方式</label>
            <select id="offer-settlement" v-model="offerSettlement">
              <option value="cash">现金结算</option>
              <option value="goods">物品交换</option>
              <option value="skill">技能互助</option>
            </select>
            <template v-if="offerSettlement === 'cash'">
              <span>¥</span>
              <input v-model="offerPrice" type="number" min="0.01" step="0.01" placeholder="报价金额" />
            </template>
            <template v-else-if="offerSettlement === 'goods'">
              <input v-model="offerItemId" type="number" min="1" placeholder="换取物后端编号" />
            </template>
            <template v-else>
              <input v-model="offerTerms" class="offer-wide" placeholder="服务内容与交付约定（必填）" />
              <input v-model="offerDue" class="offer-wide" placeholder="交付期限 yyyy-MM-dd HH:mm:ss" />
              <input v-model="offerDelivery" class="offer-wide" placeholder="交付方式（可选）" />
            </template>
            <button class="btn-blue" type="button" :disabled="sending || !canQuote(activeConversation, meId)" @click="submitQuote">提交报价</button>
            <button class="btn-outline-blue" type="button" @click="showOffer = false">取消</button>
          </div>
          <div class="message-compose-tools">
            <button type="button" :disabled="!canQuote(activeConversation, meId)" @click="showOffer = !showOffer"><Tag :size="16" /> 提出结构化报价</button>
            <button type="button" :disabled="historyLoading" @click="loadHistory(true)"><RefreshCw :size="16" /> 刷新会话</button>
            <span>{{ currentQuote ? `当前有效报价 V${currentQuote.quoteVersion ?? 0}` : '当前没有有效报价' }} · Enter 发送，Shift + Enter 换行</span>
          </div>
          <div class="message-input-row">
            <textarea v-model="draft" rows="2" :maxlength="MESSAGE_MAX_LENGTH" placeholder="输入消息，咨询品相、价格或面交方式…" aria-label="输入私信" @keydown.enter="sendOnEnter" />
            <button class="btn-blue" type="button" :disabled="sending || !draft.trim()" @click="sendMessage"><Send :size="17" /> 发送</button>
          </div>
        </div>
      </section>

      <section v-else-if="scope === 'notify' && activeNotify" class="message-dialog notify-dialog" aria-label="通知详情">
        <header class="message-dialog-head">
          <div class="message-peer">
            <span class="thread-avatar large">{{ (NOTIFY_TYPE_LABELS[activeNotify.notifyType] ?? '通').slice(0, 1) }}</span>
            <div>
              <strong>{{ activeNotify.title }}</strong>
              <span><Bell :size="14" /> {{ NOTIFY_TYPE_LABELS[activeNotify.notifyType] ?? '通知' }} · {{ formatMessageTime(activeNotify.createTime) }} · {{ activeNotify.isRead === 1 ? '已读' : '未读' }}</span>
            </div>
          </div>
          <button v-if="activeNotifyOrderId !== null" type="button" class="btn-outline-blue" @click="openBoundOrder(activeNotifyOrderId)">查看流转单 {{ activeNotifyOrderId }}</button>
        </header>
        <div class="message-history">
          <div class="notify-body">
            <p>{{ activeNotify.content }}</p>
            <p v-if="activeNotify.decision" class="notify-decision">处理结论：{{ activeNotify.decision }}</p>
            <div v-if="activeNotify.decision === 'pending'" class="quote-actions" style="margin-top: 12px;">
              <button type="button" class="btn-blue" :disabled="respondingInvite" @click="handleInviteDecision(activeNotify, 'accept')">接受技能邀约</button>
              <button type="button" class="btn-outline-blue" :disabled="respondingInvite" @click="handleInviteDecision(activeNotify, 'decline')">婉拒邀约</button>
            </div>
            <p class="notify-meta">通知编号 #{{ activeNotify.notifyId }} · 关联业务编号 {{ activeNotify.refId ?? '无' }}</p>
          </div>
        </div>
        <div class="message-compose">
          <div class="message-compose-tools">
            <button type="button" :disabled="activeNotify.isRead === 1" @click="openNotify(activeNotify)"><BadgeCheck :size="16" /> 标记本条已读</button>
            <button type="button" :disabled="!unreadCount" @click="readAllNotifies"><Bell :size="16" /> 全部标为已读</button>
            <span>未读 {{ unreadCount }} 条</span>
          </div>
        </div>
      </section>

      <div v-else class="messages-empty-state">
        <MessageCircle :size="40" />
        <h2>{{ scope === 'conversation' ? (pendingItemId !== null ? `与物品 #${pendingItemId} 开始会话` : '选择一个会话') : '选择一条通知' }}</h2>
        <p v-if="scope === 'conversation' && pendingItemId !== null">发送第一句话即会按 (物品, 发起方, 所有者) 唯一键建立或复用会话，后续消息与报价都在这里。</p>
        <p v-else-if="scope === 'conversation'">从物品详情页点击“私信卖家”，或在左侧会话列表中选择一个会话。</p>
        <p v-else>左侧列表里选择一条通知即可查看正文与关联业务。</p>
        <div v-if="scope === 'conversation' && pendingItemId !== null" class="message-input-row empty-compose">
          <textarea v-model="draft" rows="2" :maxlength="MESSAGE_MAX_LENGTH" placeholder="输入想咨询的内容，例如“还在吗？周末方便面交吗”" aria-label="发起会话" @keydown.enter="sendOnEnter" />
          <button class="btn-blue" type="button" :disabled="sending || !draft.trim()" @click="sendMessage"><Send :size="17" /> 发送</button>
        </div>
        <button type="button" class="btn-outline-blue" @click="emit('back')">返回闲置广场</button>
      </div>
    </div>
  </div>
</template>
