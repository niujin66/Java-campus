import { apiGet, apiPost } from './http'

export interface PendingItem {
  itemId: number
  ownerId: number
  title: string
  campus: string | null
  tradeMode: string
  listingKind: string
  price: number | null
  description: string | null
  coverUrl: string | null
  createTime: string | null
}

export interface PendingItemsPage {
  list: PendingItem[]
  total: number
  pages: number
  page: number
  pageSize: number
}

export const getPendingItems = (page: number, campus: string) =>
  apiGet<PendingItemsPage>('/admin/item/pending', { params: { page, campus } })

export const auditItems = (itemIds: number[], pass: boolean, reason: string) =>
  apiPost<{ updated: number; itemIds: number[] }>('/admin/item/audit', { itemIds, pass, reason })
