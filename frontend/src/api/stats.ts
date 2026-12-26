import { apiGet, http } from './http'

export interface StatsQuery {
  startDate: string
  endDate: string
  campus?: string
}

export interface StatsOverview {
  itemCount: number
  completedOrderCount: number
  donationCount: number
  breachCount: number
  updatedAt: string | null
}

export interface TrendPoint {
  date: string
  itemCount: number
  completedOrderCount: number
  donationCount: number
  breachCount: number
}

export interface StatsTrend {
  points: TrendPoint[]
}

export interface FunnelStep {
  name: string
  count: number
}

export interface StatsFunnel {
  steps: FunnelStep[]
}

export interface CampusStat {
  campus: string
  itemCount: number
  completedOrderCount: number
  donationCount: number
  breachCount: number
}

export interface StatsCampus {
  campuses: CampusStat[]
}

export interface CategoryStat {
  categoryId: number
  categoryName: string
  itemCount: number
}

export interface StatsCategory {
  categories: CategoryStat[]
}

export interface ClubDonationStat {
  clubId: number
  clubName: string
  approvedCount: number
  receivedQty: number
  distributedQty: number
}

export interface DonationStats {
  approvedCount: number
  receivedQty: number
  distributedQty: number
  pendingCount: number
  rejectedCount: number
  clubs: ClubDonationStat[]
}

export interface TradeModeStat {
  settlement: string
  orderCount: number
}

export interface StatsTradeMode {
  modes: TradeModeStat[]
}

function params(query: StatsQuery): StatsQuery {
  return {
    startDate: query.startDate,
    endDate: query.endDate,
    ...(query.campus ? { campus: query.campus } : {}),
  }
}

export function fetchStatsOverview(query: StatsQuery) {
  return apiGet<StatsOverview>('/admin/stats/overview', { params: params(query) })
}

export function fetchStatsTrend(query: StatsQuery) {
  return apiGet<StatsTrend>('/admin/stats/trend', { params: params(query) })
}

export function fetchStatsFunnel(query: StatsQuery) {
  return apiGet<StatsFunnel>('/admin/stats/funnel', { params: params(query) })
}

export function fetchStatsCampus(query: StatsQuery) {
  return apiGet<StatsCampus>('/admin/stats/campus', { params: params(query) })
}

export function fetchStatsCategory(query: StatsQuery) {
  return apiGet<StatsCategory>('/admin/stats/category', { params: params(query) })
}

export function fetchStatsDonation(query: StatsQuery) {
  return apiGet<DonationStats>('/admin/stats/donation', { params: params(query) })
}

export function fetchStatsTradeMode(query: StatsQuery) {
  return apiGet<StatsTradeMode>('/admin/stats/trade-mode', { params: params(query) })
}

/** X05：成功为带 UTF-8 BOM 的 CSV；失败为 Result JSON（由后端先校验权限与日期）。 */
export async function exportStatsCsv(query: StatsQuery): Promise<Blob> {
  const response = await http.get<Blob>('/admin/stats/export', {
    params: params(query),
    responseType: 'blob',
  })
  return response.data
}
