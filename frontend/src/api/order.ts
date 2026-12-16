import { apiGet, apiPost } from './http'

/**
 * 双模式流转（B08～B13 / X10）接口封装。
 * 契约真源：docs/04-实现/04-09_双模式流转模块_B08-B13-X10_接口与实现契约_本阶段.md 第二、四章。
 * 所有请求走 apiGet / apiPost（自动带 Cookie 与 X-CSRF-TOKEN）。
 * 注意：详情 VO 严禁包含 verifyCode（核销码属于 B31），本文件不定义该字段。
 */

/** 结算方式：物品交换 / 现金结算 / 技能互助 */
export type OrderSettlement = 'goods' | 'cash' | 'skill'
/** 流转模式：换物 / 委托（互助） */
export type OrderTradeMode = 'exchange' | 'consign'
/** 当前请求者在单中的角色，按钮可见性只允许依赖它（禁止前端自行比较 userId） */
export type ActorRole = 'from' | 'to' | 'provider' | 'admin'
/** X10 技能交付动作 */
export type SkillCompleteAction = 'submit' | 'confirm'

export interface Page<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

export interface OrderSummary {
  orderId: number
  orderNo: string
  itemId: number
  offerItemId: number | null
  tradeMode: OrderTradeMode
  settlement: OrderSettlement
  dealPrice: number | null
  orderStatus: number
  createTime: string | null
  /** 本单实际锁定的物品 ID 升序数组：goods/cash 为 [itemId, offerItemId?]；skill 仅 [itemId] */
  lockedItems: number[]
}

export interface OrderDetail extends OrderSummary {
  fromUserId: number | null
  toUserId: number | null
  actorRole: ActorRole | null
  appointTime: string | null
  appointPlace: string | null
  appointVersion: number | null
  finishTime: string | null
  serviceProviderId: number | null
  /** 技能交付进度：0 待交付 / 1 待对方确认 / 2 已确认交付 */
  serviceProgress: number | null
  serviceTerms: string | null
  serviceDue: string | null
  serviceDelivery: string | null
  closeReason: string | null
}

export interface OrderCreateInput {
  itemId: number
  tradeMode: OrderTradeMode
  settlement?: OrderSettlement
  /** settlement=goods && tradeMode=exchange 时必填（本人名下在售物品） */
  offerItemId?: number
  /** settlement=cash 时可选 */
  dealPrice?: number
  /** settlement=skill 时必填，≤500 */
  serviceTerms?: string
  /** settlement=skill 时可选，yyyy-MM-dd HH:mm:ss（Asia/Shanghai） */
  serviceDue?: string
  /** settlement=skill 时可选，≤100 */
  serviceDelivery?: string
  /** ≤200 */
  message?: string
  /** ≤36，与 fromUserId 组合唯一（幂等键） */
  requestKey: string
}

export interface MyOrdersQuery {
  page?: number
  pageSize?: number
  orderStatus?: number
}

/** 状态：0 待确认 / 1 已确认 / 2 待面交 / 3 已完成 / 4 已取消 / 5 已违约 */
export const ORDER_STATUS_LABELS: Record<number, string> = {
  0: '待确认',
  1: '已确认',
  2: '待面交',
  3: '已完成',
  4: '已取消',
  5: '已违约',
}

export const SETTLEMENT_LABELS: Record<OrderSettlement, string> = {
  goods: '物品交换',
  cash: '现金结算',
  skill: '技能互助',
}

/** 技能进度：0 待交付 / 1 待对方确认 / 2 已确认交付 */
export const SKILL_PROGRESS_LABELS: Record<number, string> = {
  0: '待交付',
  1: '待对方确认',
  2: '已确认交付',
}

export function orderStatusLabel(status: number | null | undefined): string {
  if (status === null || status === undefined) return '未知状态'
  return ORDER_STATUS_LABELS[status] ?? `状态 ${status}`
}

export function settlementLabel(settlement: OrderSettlement | null | undefined): string {
  if (!settlement) return '未指定结算方式'
  return SETTLEMENT_LABELS[settlement] ?? settlement
}

export function skillProgressLabel(progress: number | null | undefined): string {
  if (progress === null || progress === undefined) return '未开始'
  return SKILL_PROGRESS_LABELS[progress] ?? `进度 ${progress}`
}

/** B08 发起流转 */
export const createOrder = (input: OrderCreateInput) =>
  apiPost<OrderSummary>('/order/create', input)

/** B09 确认接单 */
export const confirmOrder = (orderId: number) =>
  apiPost<OrderDetail>('/order/confirm', { orderId })

/** B10 取消流转单 */
export const cancelOrder = (orderId: number, reason?: string) =>
  apiPost<OrderDetail>('/order/cancel', { orderId, reason })

/** B11 确认完成（2 → 3） */
export const finishOrder = (orderId: number) =>
  apiPost<OrderDetail>('/order/finish', { orderId })

/** X10 技能交付推进（submit 交付 / confirm 确认交付） */
export const completeSkill = (orderId: number, action: SkillCompleteAction) =>
  apiPost<OrderDetail>('/order/skill/complete', { orderId, action })

/** B12 我的流转分页列表 */
export const fetchMyOrders = (params: MyOrdersQuery = {}) =>
  apiGet<Page<OrderSummary>>('/order/my', { params })

/** B13 流转单详情 */
export const fetchOrderDetail = (orderId: number) =>
  apiGet<OrderDetail>('/order/detail', { params: { orderId } })
