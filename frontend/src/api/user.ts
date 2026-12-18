import { apiGet, apiPost } from './http'

/* ============================== 19 个人中心 ============================== */

/** B43 / B45 出参（对齐 com.csu.loop.vo.UserProfileVO，学号已脱敏）。 */
export interface UserProfileVO {
  nickname: string | null
  realName: string | null
  studentNo: string | null
  college: string | null
  campus: string | null
  contact: string | null
  role: string
  authStatus: number | null
  creditScore: number | null
  creditLevel: string | null
  onSaleCount: number
  ongoingOrderCount: number
}

/** B45 入参：严格白名单四字段。 */
export interface ProfileUpdateInput {
  realName: string
  college: string
  campus: string
  contact: string
}

/** B44 入参。 */
export interface PasswordChangeInput {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}

/** B43 GET /api/user/profile。 */
export const fetchProfile = () => apiGet<UserProfileVO>('/user/profile')

/** B45 POST /api/user/profile/update。 */
export const updateProfile = (input: ProfileUpdateInput) =>
  apiPost<UserProfileVO>('/user/profile/update', input)

/** B44 POST /api/user/password。 */
export const changePassword = (input: PasswordChangeInput) =>
  apiPost<null>('/user/password', input)

/* ============================== X06 信用摘要 ============================== */

/** 对齐 com.csu.loop.vo.CreditEntryVO。 */
export interface CreditEntryVO {
  creditLogId: number
  changeValue: number
  reasonType: string | null
  refId: number | null
  remark: string | null
  createTime: string | null
}

/** 对齐 com.csu.loop.vo.UserCreditVO.Level。 */
export interface CreditLevelVO {
  code: string
  label: string
  minScore: number
  maxScore: number | null
}

/** X06 出参：信用总分、等级刻度与近几笔流水摘要。 */
export interface UserCreditVO {
  creditScore: number | null
  creditLevel: string | null
  levelScale: CreditLevelVO[]
  recentEntries: CreditEntryVO[]
}

/** X06 GET /api/user/credit。 */
export const fetchCreditSummary = () => apiGet<UserCreditVO>('/user/credit')

/* ============================== 19 个人记录五页签 ============================== */

export interface PageResultVO<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

/** B12 我的流转（OrderSummary 投影）。 */
export interface OrderRecord {
  orderId: number
  orderNo: string
  itemId: number | null
  offerItemId: number | null
  tradeMode: string | null
  settlement: string | null
  dealPrice: number | null
  orderStatus: number
  createTime: string | null
}

/** 我的捐赠记录（DonationSummary 投影）。 */
export interface DonationRecord {
  donationId: number
  itemId: number | null
  donorId: number | null
  clubId: number | null
  auditStatus: number | null
  receivedQty: number | null
  distributedQty: number | null
  certificateNo: string | null
  auditTime: string | null
  declaredQty: number | null
}

/** 我的技能（SkillSummary 投影）。 */
export interface SkillRecord {
  skillId: number
  userId: number
  skillName: string
  skillType: number
  level: string | null
  status: number | null
}

/** 我的活动（ActivityView 投影）。 */
export interface ActivityRecord {
  activityId: number
  title: string
  campus: string | null
  startTime: string | null
  endTime: string | null
  capacity: number | null
  remaining: number | null
  status: number | null
}

/**
 * 我的流转：B12 {@code GET /api/order/my}（契约见概要设计）。
 * 该接口属于流转模块，当前 develop 尚未合入，页面会以「模块未接入」错误态兜底。
 */
export const fetchMyOrders = (page: number, pageSize = 8) =>
  apiGet<PageResultVO<OrderRecord>>('/order/my', { params: { page, pageSize } })

/**
 * 我的捐赠：个人中心按「我的」约定请求 {@code /api/donation/my}。
 * 捐赠模块当前尚未合入，接口不可用时页面展示错误态而不是伪造数据。
 */
export const fetchMyDonations = (page: number, pageSize = 8) =>
  apiGet<PageResultVO<DonationRecord>>('/donation/my', { params: { page, pageSize } })

/**
 * 我的技能：个人中心按「我的」约定请求 {@code /api/skill/my}。
 * 技能模块当前尚未合入，接口不可用时页面展示错误态而不是伪造数据。
 */
export const fetchMySkills = (page: number, pageSize = 8) =>
  apiGet<PageResultVO<SkillRecord>>('/skill/my', { params: { page, pageSize } })

/**
 * 我的活动：个人中心按「我的」约定请求 {@code /api/activity/my}。
 * 活动模块当前尚未合入，接口不可用时页面展示错误态而不是伪造数据。
 */
export const fetchMyActivities = (page: number, pageSize = 8) =>
  apiGet<PageResultVO<ActivityRecord>>('/activity/my', { params: { page, pageSize } })
