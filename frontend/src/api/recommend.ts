import { apiGet } from './http'
import type { ItemSummaryVO } from './search'

/** B26 推荐卡片：在检索列表字段上附带可解释理由。 */
export interface RecommendItemVO extends ItemSummaryVO {
  reason: string
}

export interface RecommendResultVO {
  items: RecommendItemVO[]
  degraded: boolean
}

/**
 * B26 {@code GET /api/item/recommend?campus=...}。
 *
 * <p>一次返回最多 12 条稳定候选，由首页按 4 条一屏轮转，不再请求后端换批。
 */
export function fetchRecommendations(campus: string): Promise<RecommendResultVO> {
  return apiGet<RecommendResultVO>('/item/recommend', { params: { campus } })
}
