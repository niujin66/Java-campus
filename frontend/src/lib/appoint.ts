import { ApiError } from '../api/http'
import type { OrderVerifyResult } from '../api/appoint'
import type { OrderDetail } from '../api/order'

/**
 * UI 09「预约面交与现场核销」纯逻辑库。
 *
 * 本文件不依赖 Vue，也不发请求：只做时段生成、校验、文案与错误码映射，方便 vitest 直接覆盖。
 * 契约真源：docs/03-设计/03-01_校园闲置互助流转平台_需求开发概要设计_V1.5.docx 第四章 B29 / B30 / B31。
 *
 * 时间约定：
 * - 提交给后端的 appointTime 固定为 `yyyy-MM-dd HH:mm:ss`（`buildSlotGrid` 产出的 value 正好满足）；
 * - 后端出参（appointTime / finishTime / expiresAt）为 ISO-8601，展示前统一格式化成 `yyyy-MM-dd HH:mm`；
 * - 核销码有效期 = 预约时间 + 24 小时（B31 的 expiresAt 即该时刻），超时关单阈值同为 24 小时。
 */

/** 校内公共自提点（B29 appointPlace 白名单来源，≤50 字） */
export const APPOINT_PLACES: string[] = [
  '图书馆正门',
  '二食堂门口',
  '体育馆西侧',
  '教学楼 A 座大厅',
  '南校区快递驿站',
  '大学生活动中心一层',
]

/** 可预约时段的起止（含端点）：09:00 ～ 21:00，每 30 分钟一档，共 25 档 */
export const APPOINT_SLOT_START_MINUTES = 9 * 60
export const APPOINT_SLOT_END_MINUTES = 21 * 60
export const APPOINT_SLOT_STEP_MINUTES = 30

/** 技能互助单在对方确认交付（service_progress=2）之前的统一提示 */
export const SKILL_NOT_READY_HINT =
  '技能互助单需对方确认服务交付（service_progress=2）后才能预约面交'

/** 改约后旧版本二维码立即失效的说明（页面与详情页共用同一句） */
export const APPOINT_VERSION_INVALID_HINT =
  '改约成功后旧版本二维码立即失效（旧码核销返回 2011），双方看到同一新安排'

/** 32 位十六进制核销码 */
export const VERIFY_CODE_PATTERN = /^[0-9a-fA-F]{32}$/

export interface AppointSlot {
  /** yyyy-MM-dd HH:mm:00，直接作为 B29 的 appointTime 提交 */
  value: string
  /** HH:mm，按钮上展示 */
  label: string
  disabled: boolean
}

export function buildSlotGrid(date: string, now: Date = new Date(), occupiedSlots: string[] = []): AppointSlot[] {
  const day = (date ?? '').trim()
  if (!/^\d{4}-\d{2}-\d{2}$/.test(day)) return []
  const occupied = occupiedSlots.map(item => (item ?? '').trim()).filter(Boolean)
  const slots: AppointSlot[] = []
  for (let minutes = APPOINT_SLOT_START_MINUTES; minutes <= APPOINT_SLOT_END_MINUTES; minutes += APPOINT_SLOT_STEP_MINUTES) {
    const hour = Math.floor(minutes / 60)
    const minute = minutes % 60
    const label = `${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`
    const value = `${day} ${label}:00`
    const slotTime = new Date(`${day}T${label}:00`)
    // 早于 now 的时段不可选：过去的日期整天置灰，当天只置灰已经过去的档位。
    const past = !Number.isNaN(slotTime.getTime()) && slotTime.getTime() <= now.getTime()
    // 占用数据后端未定义接口（B29 只校验时段/地点合法性），暂由调用方传入 occupiedSlots。
    const taken = occupied.includes(value) || occupied.includes(label)
    slots.push({ value, label, disabled: past || taken })
  }
  return slots
}

export function validateAppoint(input: { appointTime: string; appointPlace: string }): string | null {
  const time = (input.appointTime ?? '').trim()
  if (!time) return '请选择面交日期与具体时段'
  const matched = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2})$/.exec(time)
  if (!matched) return '面交时间格式必须为 yyyy-MM-dd HH:mm:ss'
  const minutes = Number(matched[4]) * 60 + Number(matched[5])
  if (minutes < APPOINT_SLOT_START_MINUTES || minutes > APPOINT_SLOT_END_MINUTES) {
    return '面交时段必须落在 09:00–21:00 之间'
  }
  if (Number(matched[5]) % APPOINT_SLOT_STEP_MINUTES !== 0) {
    return '面交时段只能是整点或半点（每 30 分钟一档）'
  }
  const place = (input.appointPlace ?? '').trim()
  if (!place) return '请选择校内公共自提点'
  if (place.length > 50) return '自提点名称不能超过 50 字'
  return null
}

export function formatAppointTime(value: string | null | undefined): string {
  const raw = (value ?? '').trim()
  if (!raw) return '尚未预约'
  // 兼容 ISO-8601（含毫秒/时区后缀）与契约格式 yyyy-MM-dd HH:mm:ss，统一截到分钟。
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(raw)
  return matched ? `${matched[1]} ${matched[2]}` : raw
}

export function appointVersionLabel(version: number | null | undefined): string {
  if (version === null || version === undefined) return '尚未生成'
  if (!Number.isFinite(version) || version <= 0) return '尚未生成'
  return `V${Math.trunc(version)}`
}

/**
 * 从扫码结果里提取真正的核销令牌。二维码载荷固定为
 * `campus-loop://order/verify?orderId=88&version=1&code=<32位十六进制核销码>`，提取顺序固定：
 * 1) 先 trim；
 * 2) 含 `code=` 则取 `code=` 之后、遇到 `&` 或空白为止的子串；
 * 3) 否则整体匹配 `^[0-9a-fA-F]{32}$` 就用它本身；
 * 4) 否则原样提交给后端（由后端判 2011）。
 */
export function extractVerifyCode(raw: string): string {
  const trimmed = (raw ?? '').trim()
  if (!trimmed) return ''
  const marker = trimmed.indexOf('code=')
  if (marker >= 0) {
    const rest = trimmed.slice(marker + 'code='.length)
    const stop = rest.search(/[&\s]/)
    const token = (stop >= 0 ? rest.slice(0, stop) : rest).trim()
    if (token) return token
  }
  if (VERIFY_CODE_PATTERN.test(trimmed)) return trimmed
  return trimmed
}

export function describeAppointError(error: unknown): { text: string; hint: string } {
  if (error instanceof ApiError) {
    if (error.code === 1001) {
      return {
        text: error.message || '面交时段或地点不合法',
        hint: '时段需选择 09:00–21:00 之间的整点或半点，自提点不超过 50 字。',
      }
    }
    if (error.code === 1003) {
      return {
        text: error.message || '当前身份无权操作本单的预约与核销',
        hint: '只有本单双方（发起方与物品所有者 / 技能交付方）可以查看核销码，其他账号无权预约与核销。',
      }
    }
    if (error.code === 2005) {
      return {
        text: error.message || '当前状态不允许预约或核销',
        hint: '订单需已确认（orderStatus=1）才能预约；技能单需对方确认交付（service_progress=2）后才能预约与核销。',
      }
    }
    if (error.code === 2011) {
      return {
        text: error.message || '核销码无效、已过期或已作废',
        hint: '核销码无效或已因改约作废，请让对方刷新页面重新出示当前版本二维码。',
      }
    }
    if (error.code === 2012) {
      return {
        text: error.message || '流转单已结束，无法再预约或核销',
        hint: '已完成 / 已取消 / 已违约 / 已超时关单的流转单不可继续操作。',
      }
    }
    if (error.code === 2017) {
      return {
        text: error.message || '预约版本已变化，本次提交未生效',
        hint: '预约版本已变化，请刷新后按最新版本重提。',
      }
    }
    if (error.code === 1002 || error.code === 1005) {
      return {
        text: error.message || '登录状态已失效',
        hint: '请重新登录后再进行预约与核销。',
      }
    }
    return { text: error.message || '网络或系统繁忙，请稍后重试', hint: '' }
  }
  return {
    text: error instanceof Error ? error.message : '网络或系统繁忙，请稍后重试',
    hint: '',
  }
}

/** 首次核销 vs 重复扫码（alreadyVerified=true 是幂等成功，不是失败） */
export function describeVerifyOutcome(result: OrderVerifyResult): { tone: 'success' | 'repeat'; text: string } {
  const finish = formatAppointTime(result.finishTime)
  if (result.alreadyVerified) {
    return {
      tone: 'repeat',
      text: `该码已于 ${finish} 首次核销完成，本次为重复扫码，不重复计分。`,
    }
  }
  return {
    tone: 'success',
    text: result.finishTime
      ? `核销成功，流转单已完成（完成时间 ${finish}）。`
      : '核销成功，流转单已完成。',
  }
}

/** 能预约 / 改约：已确认(1) 或 待面交(2)；技能单还需对方已确认交付(serviceProgress=2) */
export function canAppoint(order: OrderDetail | null): boolean {
  if (!order) return false
  if (order.orderStatus !== 1 && order.orderStatus !== 2) return false
  if (order.settlement === 'skill' && order.serviceProgress !== 2) return false
  return true
}

/** 能现场核销：待面交(2)；技能单还需对方已确认交付(serviceProgress=2) */
export function canVerify(order: OrderDetail | null): boolean {
  if (!order) return false
  if (order.orderStatus !== 2) return false
  if (order.settlement === 'skill' && order.serviceProgress !== 2) return false
  return true
}

/** 技能单交付确认未完成（serviceProgress≠2）时为 true：页面据此展示禁用态与提示 */
export function isSkillBlocked(order: OrderDetail | null): boolean {
  if (!order) return false
  return order.settlement === 'skill' && order.serviceProgress !== 2
}
