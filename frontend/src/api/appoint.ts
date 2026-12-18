import { apiGet, apiPost } from './http'
import type { OrderDetail } from './order'

/**
 * 预约面交与现场核销（UI 09）接口封装。
 *
 * 契约真源：docs/03-设计/03-01_校园闲置互助流转平台_需求开发概要设计_V1.5.docx 第四章 B29 / B30 / B31
 * （与前端 `docs/04-实现/04-09_双模式流转模块_B08-B13-X10_接口与实现契约_本阶段.md` 第五章衔接）。
 * 三个接口统一返回 Result<T>，http.ts 已拆包，这里拿到的就是 data。
 *
 * 铁律（不要破坏）：核销码只由 `/order/qrcode` 回传给本单双方，
 * 流转单详情（/order/detail）与预约（/order/appoint）的 VO 永不回传 verifyCode。
 * 因此本文件不把 verifyCode 挂到 OrderDetail 上，页面必须显式调用 fetchOrderQrCode 取码。
 *
 * 时间字段：出参为 ISO-8601 字符串（如 "2026-12-06T18:00:00"），
 * 入参 appointTime 必须是 `yyyy-MM-dd HH:mm:ss`（Asia/Shanghai）。
 */

/** 提交预约 / 改约入参（改约必须回传当前 appointVersion 做乐观锁） */
export interface AppointInput {
  orderId: number
  /** yyyy-MM-dd HH:mm:ss，09:00–21:00 的整点或半点 */
  appointTime: string
  /** 校内公共自提点，≤50 字 */
  appointPlace: string
  /** 当前预约版本；首次预约为 0，改约传当前 appointVersion，冲突时后端返回 2017 */
  expectedVersion: number
}

/** 核销码 / 二维码出参：仅本单双方可见（verifyCode 属于 B31，详情接口永不回传） */
export interface OrderQrCode {
  orderId: number
  /** 32 位十六进制核销码明文 */
  verifyCode: string
  /** data:image/png;base64,... 二维码图片 */
  qrImageUrl: string
  /** 该码对应的预约版本，改约后自增，旧码立即作废（核销返回 2011） */
  appointVersion: number
  /** 核销有效期 = appointTime + 24 小时 */
  expiresAt: string | null
  appointTime: string | null
  appointPlace: string | null
}

/** 现场核销出参 */
export interface OrderVerifyResult {
  orderId: number
  /** 核销成功后为 3（已完成） */
  orderStatus: number
  /** 首次核销的完成时间；重复扫码时回显原完成时间 */
  finishTime: string | null
  /** true = 该码此前已核销成功，本次为重复扫码（幂等，不重复计分） */
  alreadyVerified: boolean
}

/** 提交预约 / 改约，返回更新后的流转单详情（orderStatus 变为 2，含新的 appointVersion） */
export const submitAppoint = (input: AppointInput) =>
  apiPost<OrderDetail>('/order/appoint', input)

/** 获取当前版本的核销码与二维码（非参与方 1003 / 尚未预约 2005 / 已结束 2012） */
export const fetchOrderQrCode = (orderId: number) =>
  apiGet<OrderQrCode>('/order/qrcode', { params: { orderId } })

/** 现场核销；alreadyVerified=true 表示重复扫码，按幂等提示处理而不是失败 */
export const submitVerify = (verifyCode: string) =>
  apiPost<OrderVerifyResult>('/order/verify', { verifyCode })
