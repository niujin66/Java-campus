import { ApiError } from '../api/http'
import type { ConversationItem, MessageItem, NotifyItem, NotifyType } from '../api/notify'
import { formatPrice } from './catalog'

/**
 * UI 15「站内消息与交易报价中心」纯逻辑库。
 *
 * 本文件不依赖 Vue、不发请求：只做幂等键生成、报价卡状态判定、按钮可见性、错误码文案与展示格式化，
 * 便于 vitest 直接覆盖。契约真源：概要设计 V1.5 第四章 B32～B34 / X04 / X08 / X09。
 *
 * 三条不可违背的口径：
 * 1. <b>按钮可见性只依赖后端出参</b>（senderId / latestQuoteId / version / orderId），不猜、不缓存旧状态；
 * 2. <b>会话未读状态无法持久化</b>（trade_message 没有已读列），未读角标只统计 notify；
 * 3. 演示目录里的物品编号（如 `ipad`）不是后端物品编号，不能拿它建真实会话。
 */

/** trade_message.content 上限（schema varchar(500)） */
export const MESSAGE_MAX_LENGTH = 500
/** 请求键上限（trade_message.request_key char(36)） */
export const REQUEST_KEY_MAX_LENGTH = 36
/** 列表摘要上限（后端已截断到 80，前端再兜一层） */
export const PREVIEW_MAX_LENGTH = 80

/** 会话列表面板提示：未读只对通知生效 */
export const CONVERSATION_UNREAD_HINT =
  '未读角标只统计站内通知：trade_message 没有已读列，会话的未读状态无法持久化'

/** 04 详情页入口：本地演示物品没有后端编号 */
export const NO_REAL_ITEM_HINT =
  '该物品来自本地演示数据，没有后端物品编号，无法建立真实会话；换成后端真实物品编号即可发起报价'

/** 报价失效（不是当前有效报价）时的统一提示 */
export const QUOTE_OUTDATED_HINT = '该报价已不是当前有效报价，请刷新会话后重试'

const REQUEST_KEY_PREFIX = 'k'

/**
 * 生成一次性幂等键（≤36 字符）。
 * 同一动作的<b>重试</b>必须复用同一个 key：调用方拿到 key 后要存在页面状态里，
 * 只有"用户重新发起一次新提交"时才生成新 key。
 */
export function newRequestKey(prefix: string = REQUEST_KEY_PREFIX, now: number = Date.now()): string {
  const time = now.toString(36)
  const random = Math.random().toString(36).slice(2, 10)
  const raw = `${prefix}-${time}-${random}`
  return raw.length > REQUEST_KEY_MAX_LENGTH ? raw.slice(0, REQUEST_KEY_MAX_LENGTH) : raw
}

/** 只有纯数字（且能安全表示）的编号才是后端真实物品编号 */
export function isRealItemId(itemId: string | number | null | undefined): boolean {
  const raw = String(itemId ?? '').trim()
  if (!/^\d{1,15}$/.test(raw)) return false
  return Number.isSafeInteger(Number(raw)) && Number(raw) > 0
}

export function toRealItemId(itemId: string | number | null | undefined): number | null {
  return isRealItemId(itemId) ? Number(String(itemId).trim()) : null
}

/** 后端历史是新 → 旧，聊天窗口要按时间正序渲染 */
export function toDisplayOrder(history: MessageItem[] | null | undefined): MessageItem[] {
  return [...(history ?? [])].reverse()
}

/** 历史分页（新 → 旧）追加：第 2 页及以后拼在"更旧"的那一端 */
export function appendOlderHistory(current: MessageItem[], older: MessageItem[]): MessageItem[] {
  const seen = new Set(current.map(item => item.messageId))
  return [...current, ...older.filter(item => !seen.has(item.messageId))]
}

export function previewText(text: string | null | undefined, max: number = PREVIEW_MAX_LENGTH): string {
  const raw = (text ?? '').trim()
  if (raw.length <= max) return raw
  return `${raw.slice(0, max)}…`
}

/** 时间展示：今天只给 HH:mm，其余给 MM-DD HH:mm；解析不了就原样返回 */
export function formatMessageTime(value: string | null | undefined, now: Date = new Date()): string {
  const raw = (value ?? '').trim()
  if (!raw) return ''
  const matched = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/.exec(raw)
  if (!matched) return raw
  const [, year, month, day, hour, minute] = matched
  const sameDay = Number(year) === now.getFullYear()
    && Number(month) === now.getMonth() + 1
    && Number(day) === now.getDate()
  return sameDay ? `${hour}:${minute}` : `${month}-${day} ${hour}:${minute}`
}

export function notifyTypeLabel(type: NotifyType | string | null | undefined): string {
  switch (type) {
    case 'order': return '流转单'
    case 'audit': return '审核'
    case 'credit': return '诚信积分'
    case 'system': return '系统通知'
    default: return '通知'
  }
}

/** 未读角标文案（>99 收敛成 99+） */
export function unreadBadgeText(count: number | null | undefined): string {
  const value = Number(count ?? 0)
  if (!Number.isFinite(value) || value <= 0) return ''
  return value > 99 ? '99+' : String(Math.trunc(value))
}

// ------------------------------------------------------------------ 报价卡

export interface QuoteView {
  messageId: number
  version: number
  senderId: number
  /** 现金金额（settlement=cash） */
  dealPrice: number | null
  offerItemId: number | null
  serviceTerms: string | null
  serviceDue: string | null
  serviceDelivery: string | null
  settlement: MessageItem['settlement']
  /** 纯文本描述，列表与卡片共用 */
  summary: string
}

export function isQuote(message: MessageItem | null | undefined): boolean {
  return !!message && message.kind === 'quote'
}

/** 把一条 quote 消息翻译成人话（金额/换取物/服务约定三选一） */
export function describeQuote(message: MessageItem): string {
  if (!isQuote(message)) return ''
  const version = quoteVersionLabel(message.quoteVersion)
  if (message.settlement === 'cash') {
    const price = message.dealPrice === null || message.dealPrice === undefined
      ? '未填金额'
      : formatPrice(message.dealPrice)
    return `${version} 现金 ${price}`
  }
  if (message.settlement === 'goods') {
    const offer = message.offerItemId === null || message.offerItemId === undefined
      ? '未指定换取物'
      : `换取物 #${message.offerItemId}`
    return `${version} 换物 · ${offer}`
  }
  if (message.settlement === 'skill') {
    const terms = (message.serviceTerms ?? '').trim() || '未填写服务内容'
    const due = formatMessageTime(message.serviceDue)
    const delivery = (message.serviceDelivery ?? '').trim()
    const extras = [due ? `截止 ${due}` : '', delivery].filter(Boolean).join(' · ')
    return `${version} 技能互助 · ${terms}${extras ? `（${extras}）` : ''}`
  }
  return `${version} 报价`
}

export function quoteVersionLabel(version: number | null | undefined): string {
  if (version === null || version === undefined || !Number.isFinite(version) || version <= 0) return '报价'
  return `V${Math.trunc(version)}`
}

export function toQuoteView(message: MessageItem): QuoteView | null {
  if (!isQuote(message)) return null
  return {
    messageId: message.messageId,
    version: Number(message.quoteVersion ?? 0),
    senderId: message.senderId,
    dealPrice: message.dealPrice,
    offerItemId: message.offerItemId,
    serviceTerms: message.serviceTerms,
    serviceDue: message.serviceDue,
    serviceDelivery: message.serviceDelivery,
    settlement: message.settlement,
    summary: describeQuote(message),
  }
}

/**
 * 报价卡状态：
 * - `current` 当前有效报价（可被接受 / 拒绝 / 撤回）；
 * - `superseded` 已被新版本取代（V1 被 V2 取代后仍保留在历史里）；
 * - `cleared` 已被拒绝 / 撤回（会话指针为空，但此行仍在）。
 */
export type QuoteStatus = 'current' | 'superseded' | 'cleared'

export function quoteStatus(conversation: ConversationItem | null, message: MessageItem, history: MessageItem[] = []): QuoteStatus {
  if (!conversation || !isQuote(message)) return 'superseded'
  if (conversation.latestQuoteId === message.messageId) return 'current'
  const mine = Number(message.quoteVersion ?? 0)
  const current = currentQuoteVersion(conversation, history)
  if (current !== null) return mine < current ? 'superseded' : 'cleared'
  // 会话指针为空：被更高版本取代过的是 superseded，本就是最高版本的是被拒绝/撤回
  const highest = highestQuoteVersion(history)
  return highest !== null && mine < highest ? 'superseded' : 'cleared'
}

/** 当前有效报价的版本号：history 里 messageId == latestQuoteId 的那条 */
export function currentQuoteVersion(conversation: ConversationItem | null, history: MessageItem[] = []): number | null {
  if (!conversation || conversation.latestQuoteId === null || conversation.latestQuoteId === undefined) return null
  const found = history.find(item => item.messageId === conversation.latestQuoteId)
  return found ? Number(found.quoteVersion ?? 0) : null
}

/** 历史里出现过的最高报价版本（用于把"被取代"和"被撤回"区分开） */
export function highestQuoteVersion(history: MessageItem[]): number | null {
  let max: number | null = null
  for (const message of history) {
    if (!isQuote(message)) continue
    const version = Number(message.quoteVersion ?? 0)
    if (max === null || version > max) max = version
  }
  return max
}

/** 按版本号归并报价时间线（V1 → V2 → …）：同一版本只保留最早那条 */
export function quoteTimeline(history: MessageItem[]): QuoteView[] {
  const byVersion = new Map<number, MessageItem>()
  for (const message of history) {
    if (!isQuote(message)) continue
    const version = Number(message.quoteVersion ?? 0)
    const existing = byVersion.get(version)
    if (!existing || message.messageId < existing.messageId) byVersion.set(version, message)
  }
  return [...byVersion.entries()]
    .sort((a, b) => a[0] - b[0])
    .map(([, message]) => toQuoteView(message))
    .filter((view): view is QuoteView => view !== null)
}

// ------------------------------------------------------------------ 按钮可见性

/** 会话已成交（orderId 非空）后不能再报价 / 拒绝 / 撤回 */
export function isClosed(conversation: ConversationItem | null): boolean {
  return !!conversation && conversation.orderId !== null && conversation.orderId !== undefined
}

export function isParticipant(conversation: ConversationItem | null, meId: number | null): boolean {
  if (!conversation || meId === null) return false
  return meId === conversation.initiatorId || meId === conversation.ownerId
}

/** 能发起新报价：会话参与方、未成交 */
export function canQuote(conversation: ConversationItem | null, meId: number | null = null): boolean {
  if (!conversation || isClosed(conversation)) return false
  return meId === null || isParticipant(conversation, meId)
}

/** 能接受：不是自己发的、且正是会话上的当前有效报价、会话未成交 */
export function canAcceptQuote(conversation: ConversationItem | null, message: MessageItem | null, meId: number | null): boolean {
  if (!conversation || !message || isClosed(conversation)) return false
  if (!isQuote(message)) return false
  if (conversation.latestQuoteId !== message.messageId) return false
  return meId === null || message.senderId !== meId
}

/** 能拒绝：与接受同条件（只有接收方能拒绝） */
export function canRejectQuote(conversation: ConversationItem | null, message: MessageItem | null, meId: number | null): boolean {
  return canAcceptQuote(conversation, message, meId)
}

/** 能撤回：会话未成交 + 当前有效报价是我自己发的 */
export function canWithdrawQuote(conversation: ConversationItem | null, message: MessageItem | null, meId: number | null): boolean {
  if (!conversation || !message || isClosed(conversation)) return false
  if (!isQuote(message)) return false
  if (conversation.latestQuoteId !== message.messageId) return false
  return meId === null || message.senderId === meId
}

/** 能直接看流转单：成交后从会话跳到 08 */
export function canOpenOrder(conversation: ConversationItem | null): conversation is ConversationItem & { orderId: number } {
  return !!conversation && conversation.orderId !== null && conversation.orderId !== undefined
}

// ------------------------------------------------------------------ 列表与错误

export function conversationTitle(conversation: ConversationItem | null, fallback = '校园闲置'): string {
  if (!conversation) return fallback
  const name = (conversation.peerName ?? '').trim()
  if (name) return name
  const title = (conversation.itemTitle ?? '').trim()
  return title || `会话 #${conversation.conversationId}`
}

export function conversationSubtitle(conversation: ConversationItem | null, fallback = '校园闲置'): string {
  const title = (conversation?.itemTitle ?? '').trim()
  return title || fallback
}

/** 会话预览：报价类消息显示报价摘要，文本消息显示正文 */
export function conversationPreview(conversation: ConversationItem | null): string {
  if (!conversation) return ''
  const kind = conversation.lastMessageKind
  const preview = (conversation.lastMessagePreview ?? '').trim()
  if (kind === 'quote') return preview ? `[报价] ${preview}` : '[结构化报价]'
  return preview
}

/** 列表匹配：联系人或物品标题 */
export function matchesConversation(conversation: ConversationItem, keyword: string): boolean {
  const needle = keyword.trim().toLowerCase()
  if (!needle) return true
  const haystack = `${conversation.peerName ?? ''} ${conversation.itemTitle ?? ''} ${conversation.lastMessagePreview ?? ''}`
  return haystack.toLowerCase().includes(needle)
}

export function matchesNotify(notify: NotifyItem, keyword: string): boolean {
  const needle = keyword.trim().toLowerCase()
  if (!needle) return true
  return `${notify.title} ${notify.content}`.toLowerCase().includes(needle)
}

export function hasMorePage(page: { page: number; pages: number; total: number } | null | undefined): boolean {
  if (!page) return false
  const pages = Number(page.pages ?? 0)
  const current = Number(page.page ?? 0)
  if (pages > 0) return current < pages
  return Number(page.total ?? 0) > 0 && current < Number(page.total ?? 0)
}

/** 通知列表分页合并：按 notifyId 去重（标记已读会改写同一行） */
export function mergeNotifies(current: NotifyItem[], incoming: NotifyItem[]): NotifyItem[] {
  const byId = new Map<number, NotifyItem>()
  for (const item of [...current, ...incoming]) byId.set(item.notifyId, item)
  return [...byId.values()].sort((a, b) => b.notifyId - a.notifyId)
}

/** 会话列表分页合并：按 conversationId 去重，后到的（更新的）快照覆盖旧快照 */
export function mergeConversations(current: ConversationItem[], incoming: ConversationItem[]): ConversationItem[] {
  const byId = new Map<number, ConversationItem>()
  for (const item of [...current, ...incoming]) byId.set(item.conversationId, item)
  return [...byId.values()]
}

/** 某条通知在本地标记为已读（不依赖重新拉列表） */
export function applyLocalRead(list: NotifyItem[], notifyId: number): NotifyItem[] {
  return list.map(item => (item.notifyId === notifyId ? { ...item, isRead: 1 } : item))
}

export function applyLocalReadAll(list: NotifyItem[], type?: NotifyType): NotifyItem[] {
  return list.map(item => (!type || item.notifyType === type ? { ...item, isRead: 1 } : item))
}

/**
 * X09 错误码文案。前端只做"能做什么"的翻译，不掩盖后端判定：
 * 1001 入参、1003 越权、2002 金额、2004 物品被占、2005 状态、2016 加急过期、2017 版本冲突。
 */
export function describeConversationError(error: unknown): { text: string; hint: string } {
  if (error instanceof ApiError) {
    switch (error.code) {
      case 1001:
        return { text: error.message || '提交内容不合规', hint: '请检查内容长度（≤500 字）、报价金额与交付期限格式后重试。' }
      case 1003:
        return { text: error.message || '当前身份无权操作该会话', hint: '只有会话参与双方可以查看与操作；单条通知只有收件人本人可以标记已读。' }
      case 2002:
        return { text: error.message || '报价金额不合法', hint: '现金报价必须大于 0 且不超过 99999999.99。' }
      case 2004:
        return { text: error.message || '物品已被占用或不可交换', hint: '目标物品已被抢先占用，或你选择的换取物已不在售，请刷新后重试。' }
      case 2005:
        return { text: error.message || '当前会话状态不允许该操作', hint: '会话一旦成交（orderId 非空）就不能再报价、拒绝或撤回；请到流转单详情继续。' }
      case 2016:
        return { text: error.message || '加急需求已过截止时间', hint: '该加急收已过 urgentUntil，接受报价会被拒绝，可请对方重新发布。' }
      case 2017:
        return { text: error.message || QUOTE_OUTDATED_HINT, hint: '协商版本或当前有效报价已变化，请刷新会话后按最新版本重新操作。' }
      case 1002:
      case 1005:
        return { text: error.message || '登录状态已失效', hint: '请重新登录后再进入消息中心。' }
      default:
        return { text: error.message || '网络或系统繁忙，请稍后重试', hint: '' }
    }
  }
  return { text: error instanceof Error ? error.message : '网络或系统繁忙，请稍后重试', hint: '' }
}
