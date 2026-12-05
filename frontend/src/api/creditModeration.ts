import { apiGet, apiPost } from './http'

export interface Page<T> { list: T[]; total: number; page: number; pages: number; pageSize: number }
export interface CreditEntry {
  creditLogId: number
  changeValue: number
  reasonType: string | null
  refId: number | null
  remark: string | null
  createTime: string | null
  appealStatus: number | null
}

export const creditReasons: Record<string, string> = {
  publish: '物品审核通过', finish: '完成流转', good_review: '收到好评', no_show: '爽约',
  report_valid: '举报核实扣分', timeout: '超时', appeal_refund: '申诉退分',
}

export const reportTypes: Record<string, string> = {
  MISLEADING: '描述不实', PROHIBITED: '违规物品', NO_SHOW: '恶意爽约',
  HARASSMENT: '骚扰或欺诈', OTHER: '其他', APPEAL: '积分申诉',
}

export interface CaseView {
  reportId: number
  reporterId: number
  itemId: number | null
  reportType: string
  reportContent: string
  handleStatus: number
  handleTime: string | null
  handleRemark: string | null
  refId: number | null
  decision: string | null
  createTime: string | null
  itemTitle: string | null
  itemOwnerId: number | null
  originalDelta: number | null
  originalReason: string | null
  originalBusinessRef: number | null
}

export interface Category { id: number; name: string; parentId: number | null; sortNo: number; isShow: number }
export interface PublicationPolicy {
  creditScore: number
  canPublish: boolean
  observation: boolean
  restrictedByAdmin: boolean
  categories: Category[]
}

interface CaseState { reportId: number; handleStatus: number }

export interface CompletedOrder {
  orderId: number
  orderNo: string
  finishTime: string
  reviewId: number | null
  canReview: boolean
}

export interface ReviewEligibility {
  orderId: number
  orderNo: string
  orderStatus: number
  otherUserId: number
  deadline: string | null
  reviewId: number | null
  canReview: boolean
}

export interface ReviewView {
  reviewId: number
  score: number
  content: string | null
  tags: string[]
  createTime: string
  reviewerName: string
}

export const getCreditLedger = (page: number, reasonType: string) =>
  apiGet<Page<CreditEntry>>('/credit/log', { params: { page, reasonType } })
export const getPublicationPolicy = () => apiGet<PublicationPolicy>('/credit/policy')
export const checkPublication = (categoryIds: number[]) =>
  apiPost<null>('/credit/publish-check', { categoryIds })
export const appealCredit = (creditLogId: number, reason: string) =>
  apiPost<CaseState>('/credit/appeal', { creditLogId, reason })
export const getReviewEligibility = (orderId: number) =>
  apiGet<ReviewEligibility>('/review/eligibility', { params: { orderId } })
export const getCompletedOrders = (page: number) =>
  apiGet<Page<CompletedOrder>>('/review/orders', { params: { page } })
export const getReviews = (userId: number, page = 1) =>
  apiGet<Page<ReviewView>>('/review/list', { params: { userId, page } })
export const submitReview = (orderId: number, score: number, content: string, tags: string[]) =>
  apiPost<{ reviewId: number }>('/review/submit', { orderId, score, content, tags })
export const createReport = (itemId: number, reportType: string, content: string) =>
  apiPost<CaseState>('/report/create', { itemId, reportType, content })
export const getReports = (page: number, handleStatus?: number, reportType?: string) =>
  apiGet<Page<CaseView>>('/admin/report/list', { params: { page, handleStatus, reportType } })
export const handleReport = (reportId: number, decision: string, remark: string) =>
  apiPost<CaseState>('/admin/report/handle', { reportId, decision, remark })
export const getCategoryDictionary = () =>
  apiPost<{ categories: Category[] }>('/admin/dict/category', { action: 'list' })
export const saveCategory = (category: { id?: number; name: string; parentId: number; sortNo: number }) =>
  apiPost<{ id: number; isShow: number }>('/admin/dict/category', { action: 'upsert', ...category })
export const hideCategory = (id: number) =>
  apiPost<{ id: number; isShow: number }>('/admin/dict/category', { action: 'hide', id })
