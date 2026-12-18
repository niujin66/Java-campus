import { apiGet, apiPost } from './http'
import type { Page } from './order'

/**
 * 闲置快捐通道（B18～B21 / X11 / X12 / X17）接口封装
 * 对齐后端 DonationController 与 VO 契约
 */
export interface ClubOption {
  clubId: number
  clubName: string
  campus: string | null
}

/** 与 sql/data.sql 初始化公益社团账号对齐 */
export const DEFAULT_CLUB_OPTIONS: ClubOption[] = [
  { clubId: 2, clubName: '中南大学爱心社', campus: '本部' },
  { clubId: 3, clubName: '中南绿芽环保社', campus: '新校区' },
  { clubId: 4, clubName: '中南青年志愿者协会', campus: '铁道' },
]

export interface DonationSummary {
  donationId: number
  itemId: number
  donorId: number
  clubId: number
  /** 0 待审核 / 1 通过 / 2 驳回 */
  auditStatus: number
  receivedQty: number | null
  distributedQty: number
  certificateNo: string | null
  auditTime: string | null
  declaredQty: number
}

export interface DonationApplyResult {
  donationId: number
  auditStatus: number
}

export interface DonationAuditResult {
  donationId: number
  auditStatus: number
  certificateNo: string | null
}

export interface DonationDistributeResult {
  donationId: number
  receivedQty: number
  distributedQty: number
  distributedAt: string | null
}

export interface DonationVerifyInfo {
  certificateNo: string
  clubName: string
  itemTitle: string
  receivedQty: number
  auditTime: string | null
  valid: boolean
}

export function donationStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case 0: return '待核验'
    case 1: return '已接收'
    case 2: return '已驳回'
    default: return '未知状态'
  }
}

export const applyDonation = (input: { itemId: number; clubId: number; declaredQty: number }) =>
  apiPost<DonationApplyResult>('/donation/apply', input)

export const fetchDonationList = (params: { page?: number; pageSize?: number; auditStatus?: number } = {}) =>
  apiGet<Page<DonationSummary>>('/donation/list', { params })

export const auditDonation = (input: {
  donationId: number
  pass: boolean
  receivedQty?: number
  remark?: string
}) => apiPost<DonationAuditResult>('/donation/audit', input)

export const distributeDonation = (input: {
  donationId: number
  /** 本次发放数量（须 >= 1，且 expectedTotal + distributedTotal <= receivedQty） */
  distributedTotal: number
  /** 期望当前累计已发放数（乐观锁基准） */
  expectedTotal: number
  destination: string
  requestKey: string
}) => apiPost<DonationDistributeResult>('/donation/distribute', input)

export const verifyDonationCertificate = (token: string) =>
  apiGet<DonationVerifyInfo>('/donation/verify', { params: { token } })

export function certificatePdfUrl(donationId: number): string {
  return `/api/donation/certificate/${donationId}`
}

export function ledgerExportUrl(startDate: string, endDate: string): string {
  const qs = new URLSearchParams({ startDate, endDate })
  return `/api/donation/ledger?${qs.toString()}`
}
