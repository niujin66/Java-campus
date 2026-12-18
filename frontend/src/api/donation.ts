import { apiGet, apiPost } from './http'
import type { Page } from './order'

/**
 * 闲置快捐通道（B18～B21 / X11 / X12 / X17）接口封装
 */
export interface ClubOption {
  clubId: number
  clubName: string
  campus: string | null
}

export interface DonationSummary {
  donationId: number
  itemId: number
  itemTitle: string | null
  donorId: number
  clubId: number
  clubName: string | null
  /** 0 待审核 / 1 通过 / 2 驳回 */
  auditStatus: number
  declaredQty: number
  receivedQty: number | null
  distributedQty: number
  certificateNo: string | null
  verifyToken: string | null
  auditRemark: string | null
  auditTime: string | null
  distributedAt: string | null
  createTime: string | null
}

export interface DonationAuditResult {
  donationId: number
  auditStatus: number
  receivedQty: number | null
  certificateNo: string | null
  verifyToken: string | null
}

export interface DonationDistributeResult {
  donationId: number
  receivedQty: number
  distributedQty: number
  remainingQty: number
  distributedAt: string | null
}

export interface DonationVerifyInfo {
  certificateNo: string
  clubName: string
  itemTitle: string
  receivedQty: number
  auditTime: string | null
}

export function donationStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case 0: return '待核验'
    case 1: return '已接收'
    case 2: return '已驳回'
    default: return '未知状态'
  }
}

export const fetchDonationClubs = () =>
  apiGet<ClubOption[]>('/donation/clubs')

export const applyDonation = (input: { itemId: number; clubId: number; declaredQty: number }) =>
  apiPost<DonationSummary>('/donation/apply', input)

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
  distributedTotal: number
  expectedTotal: number
  destination: string
  requestKey: string
}) => apiPost<DonationDistributeResult>('/donation/distribute', input)

export const verifyDonationCertificate = (token: string) =>
  apiGet<DonationVerifyInfo>('/donation/verify', { params: { token } })

export function certificatePdfUrl(donationId: number): string {
  return `/api/donation/certificate/${donationId}`
}

export function ledgerExportUrl(startDate?: string, endDate?: string): string {
  const qs = new URLSearchParams()
  if (startDate) qs.set('startDate', startDate)
  if (endDate) qs.set('endDate', endDate)
  const suffix = qs.toString()
  return suffix ? `/api/donation/ledger?${suffix}` : '/api/donation/ledger'
}
