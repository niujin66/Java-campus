import { apiGet, apiPost } from './http'
import { SETTLEMENT_LABELS as ORDER_SETTLEMENT_LABELS, type OrderSettlement } from './order'

/**
 * 站内消息通知（B32～B34 / X04）与交易会话报价（X08 / X09）接口封装。
 *
 * 契约真源：docs/03-设计/03-01_校园闲置互助流转平台_需求开发概要设计_V1.5.docx 第四章，
 * 以及本阶段契约文档《04-11_站内消息与交易会话报价模块_B32-B34-X04-X08-X09_接口与实现契约》。
 *
 * 三点口径必须与后端一致，前端不得自行发明：
 * 1. 操作人只来自会话（后端 @RequestAttribute 取 LoginService.REQUEST_ACCOUNT），本文件不传任何 userId；
 * 2. 会话未读状态<b>不存在</b>：trade_message 没有已读列，未读角标只统计 notify（B34）；
 * 3. 写操作全部带 requestKey（≤36）与 expectedVersion（协商版本），由后端唯一键 + CAS 兜底幂等。
 */

export interface Page<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

/** notify.notify_type 冻结值域（schema 注释） */
export type NotifyType = 'order' | 'audit' | 'credit' | 'system'

export interface NotifyItem {
  notifyId: number
  title: string
  content: string
  notifyType: NotifyType
  /** 0 未读 / 1 已读 */
  isRead: number
  createTime: string | null
  /** 业务关联主键：order 类通知即流转单号，其余类型语义各不相同 */
  refId: number | null
  decision: string | null
}

export interface NotifyListQuery {
  type?: NotifyType
  isRead?: 0 | 1
  page?: number
  pageSize?: number
}

export interface NotifyReadState {
  notifyId: number
  isRead: number
}

export interface UnreadCount {
  unreadCount: number
}

export interface NotifyReadAllResult {
  /** 本次实际更新的行数 */
  updated: number
}

export interface ConversationItem {
  conversationId: number
  itemId: number
  initiatorId: number
  ownerId: number
  /** 协商版本：报价/拒绝/撤回/接受都会 +1，前端按钮必须回传当前值 */
  version: number
  /** 当前有效报价消息编号；拒绝或撤回后为 null（旧报价行仍保留在历史里） */
  latestQuoteId: number | null
  lastMessageTime: string | null
  /** 成交后的正式流转单号（08 页面），未成交为 null */
  orderId: number | null
  peerId: number | null
  peerName: string | null
  itemTitle: string | null
  itemPrice: number | null
  lastMessageKind: string | null
  lastMessageSenderId: number | null
  lastMessagePreview: string | null
}

export interface MessageItem {
  messageId: number
  senderId: number
  /** text 普通消息 / quote 结构化报价 */
  kind: string
  content: string | null
  quoteVersion: number | null
  settlement: OrderSettlement | null
  dealPrice: number | null
  offerItemId: number | null
  serviceTerms: string | null
  createTime: string | null
  serviceDue: string | null
  serviceDelivery: string | null
}

export interface ConversationDetail {
  conversation: ConversationItem
  /** 倒序（新 → 旧），渲染前用 lib/messages 的 toDisplayOrder 反转 */
  history: Page<MessageItem>
}

export type ConversationAction = 'send' | 'quote' | 'accept' | 'reject' | 'withdraw'

export interface ConversationActionInput {
  action: ConversationAction
  /** ≤36，同一动作的重试必须复用同一个 key */
  requestKey: string
  /** 已有会话必填（或首次 send 用 itemId 建会话） */
  conversationId?: number
  /** 首次 send 的目标物品编号（必须是后端真实物品编号） */
  itemId?: number
  content?: string
  expectedVersion?: number
  quoteId?: number
  settlement?: OrderSettlement
  dealPrice?: number
  offerItemId?: number
  serviceTerms?: string
  serviceDue?: string
  serviceDelivery?: string
}

export interface ConversationActionResult {
  conversationId: number
  messageId: number | null
  version: number
  orderId: number | null
}

/** B32 我的通知分页列表（type / isRead 可选收窄） */
export const fetchNotifies = (params: NotifyListQuery = {}) =>
  apiGet<Page<NotifyItem>>('/notify/list', { params })

/** B33 单条标为已读（非本人记录后端统一返回 1003） */
export const markNotifyRead = (notifyId: number) =>
  apiPost<NotifyReadState>('/notify/read', { notifyId })

/** B34 当前用户未读数（同期只统计 notify） */
export const fetchUnreadCount = () => apiGet<UnreadCount>('/notify/unreadCount')

/** X04 全部标为已读，可传 type 收窄；返回本次更新行数 */
export const markAllNotifiesRead = (type?: NotifyType) =>
  apiPost<NotifyReadAllResult>('/notify/readAll', undefined, type ? { params: { type } } : undefined)

/** X08 我参与的交易会话分页列表 */
export const fetchConversations = (params: { page?: number; pageSize?: number } = {}) =>
  apiGet<Page<ConversationItem>>('/notify/conversations', { params })

/** X08 单个会话 + 历史消息分页（history 为新 → 旧） */
export const fetchConversationDetail = (
  conversationId: number,
  params: { page?: number; pageSize?: number } = {},
) => apiGet<ConversationDetail>('/notify/conversations', { params: { ...params, conversationId } })

/** X09 会话统一动作：发送 / 报价 / 接受 / 拒绝 / 撤回 */
export const actConversation = (input: ConversationActionInput) =>
  apiPost<ConversationActionResult>('/notify/conversation/action', input)

export const NOTIFY_TYPE_LABELS: Record<NotifyType, string> = {
  order: '流转单',
  audit: '审核',
  credit: '诚信积分',
  system: '系统',
}

/** 结算方式中文名复用 B08 流转单那一份，避免两处定义漂移 */
export const SETTLEMENT_LABELS = ORDER_SETTLEMENT_LABELS

/** 报价与流转单共用同一套结算方式取值 */
export type { OrderSettlement }
