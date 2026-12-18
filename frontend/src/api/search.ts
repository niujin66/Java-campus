import { apiGet } from './http'
import type {
  ItemCategoryNode,
  ItemListingKind,
  ItemTradeMode,
  PageResultVO,
} from './item'

/**
 * 「物品检索与筛选」接口层（B27、B28、X03）。
 *
 * <p>所有条件都作为查询参数发给后端；前端只负责页码重置与展示，
 * 不在这里做任何结果过滤、分页或排序。
 */

export type ItemSearchSort = 'latest' | 'hot' | 'price_asc'

/** B27 列表卡片出参（对齐后端 ItemSummaryVO，已脱敏）。 */
export interface ItemSummaryVO {
  id: number
  title: string
  categoryId: number | null
  conditionLevel: string | null
  tradeMode: ItemTradeMode
  price: number | null
  expectItem: string | null
  allowSkill: number
  campus: string | null
  coverUrl: string | null
  status: number
  listingKind: ItemListingKind
  urgentUntil: string | null
  batchKey: string | null
  batchRemaining: number | null
  viewCount: number | null
  createTime: string | null
  ownerName: string | null
  ownerCredit: number | null
}

/** B27 检索出参：在标准分页字段上附带批次余量、空态补位与空态文案。 */
export interface ItemSearchResultVO extends PageResultVO<ItemSummaryVO> {
  batchRemaining: number | null
  recommendations: ItemSummaryVO[]
  emptyTip: string | null
}

/** B27 查询参数。 */
export interface ItemSearchParams {
  keyword?: string
  categoryId?: number | null
  campus?: string | null
  tradeMode?: ItemTradeMode | ''
  allowSkill?: 0 | 1
  urgent?: boolean
  listingKind?: ItemListingKind | ''
  conditionLevel?: string
  batchKey?: string
  sort?: ItemSearchSort
  page?: number
  pageSize?: number
}

function normalizedPage(page?: number): number {
  return page && page > 0 ? Math.trunc(page) : 1
}

function normalizedPageSize(pageSize?: number): number {
  return pageSize && pageSize > 0 ? Math.min(Math.trunc(pageSize), 100) : 12
}

function toQuery(params: ItemSearchParams): Record<string, string | number> {
  const query: Record<string, string | number> = {
    page: normalizedPage(params.page),
    pageSize: normalizedPageSize(params.pageSize),
    sort: params.sort ?? 'latest',
  }
  const keyword = params.keyword?.trim()
  if (keyword) query.keyword = keyword
  if (params.categoryId !== null && params.categoryId !== undefined) query.categoryId = params.categoryId
  if (params.campus) query.campus = params.campus
  if (params.tradeMode) query.tradeMode = params.tradeMode
  if (params.allowSkill !== undefined) query.allowSkill = params.allowSkill
  if (params.urgent !== undefined) query.urgent = String(params.urgent)
  if (params.listingKind) query.listingKind = params.listingKind
  if (params.conditionLevel) query.conditionLevel = params.conditionLevel
  if (params.batchKey) query.batchKey = params.batchKey
  return query
}

/** B27 {@code GET /api/item/search}。 */
export function fetchItemSearch(params: ItemSearchParams = {}): Promise<ItemSearchResultVO> {
  return apiGet<ItemSearchResultVO>('/item/search', { params: toQuery(params) })
}

/** B28 {@code GET /api/item/categories}：is_show=1 的两级分类树。 */
export function fetchItemCategories(): Promise<ItemCategoryNode[]> {
  return apiGet<ItemCategoryNode[]>('/item/categories')
}

/** X03 {@code GET /api/item/hot}：按校区过滤的在售热门分页。 */
export function fetchHotItems(params: {
  campus?: string | null
  page?: number
  pageSize?: number
} = {}): Promise<PageResultVO<ItemSummaryVO>> {
  const query: Record<string, string | number> = {
    page: normalizedPage(params.page),
    pageSize: normalizedPageSize(params.pageSize),
  }
  if (params.campus) query.campus = params.campus
  return apiGet<PageResultVO<ItemSummaryVO>>('/item/hot', { params: query })
}
