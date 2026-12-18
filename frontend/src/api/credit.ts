import { apiGet, apiPost } from './http'

/**
 * 14 信用档案（B22 / B25）前端接口层。
 *
 * <p>当前 develop 上信用模块（B22/B25）尚未合入，接口按概要设计契约预先对接：
 * 不可用时页面会降级为 X06 的近几笔摘要，并隐藏完整流水的申诉入口。
 */
export interface PageResult<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

export interface CreditEntry {
  creditLogId: number
  changeValue: number
  reasonType: string | null
  refId: number | null
  remark: string | null
  createTime: string | null
}

/** 变动原因文案，和信用流水 reason_type 对齐。 */
export const creditReasons: Record<string, string> = {
  publish: '物品审核通过',
  finish: '完成流转',
  good_review: '收到好评',
  no_show: '爽约',
  report_valid: '举报核实扣分',
  timeout: '超时',
  appeal_refund: '申诉退分',
}

/** B22 GET /api/credit/log：本人积分流水，按时间倒序分页。 */
export const fetchCreditLedger = (page: number, reasonType?: string) =>
  apiGet<PageResult<CreditEntry>>('/credit/log', {
    params: { page, reasonType: reasonType || undefined },
  })

/** B25 POST /api/credit/appeal：仅本人可对单笔扣分发起申诉。 */
export const appealCredit = (creditLogId: number, reason: string) =>
  apiPost<{ reportId: number; handleStatus: number }>('/credit/appeal', { creditLogId, reason })
