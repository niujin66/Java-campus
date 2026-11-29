import { categories, type Listing } from '../data/items'

export interface ListingFilters {
  keyword?: string
  category?: string
  subcategory?: string
  campus?: string
  minPrice?: number
  maxPrice?: number
  mode?: string
  sort?: 'newest' | 'priceAsc' | 'priceDesc' | 'popular'
}

export const categoryOptions = categories.map(category => category.name)

export function getSubcategories(category: string): string[] {
  return categories.find(item => item.name === category)?.subcategories ?? []
}

export function formatPrice(price: number): string {
  if (price === 0) return '免费'
  return `¥${price.toLocaleString('zh-CN')}`
}

export function filterListings(items: Listing[], filters: ListingFilters = {}): Listing[] {
  const keyword = (filters.keyword ?? '').trim().toLocaleLowerCase()
  const lower = filters.minPrice != null && Number.isFinite(filters.minPrice) ? filters.minPrice : 0
  const upper = filters.maxPrice != null && Number.isFinite(filters.maxPrice) ? filters.maxPrice : Infinity

  const result = items.filter(item => {
    if (keyword && ![item.title, item.category, item.subcategory, item.description, item.seller]
      .some(text => text.toLocaleLowerCase().includes(keyword))) return false
    if (filters.category && filters.category !== '全部' && item.category !== filters.category) return false
    if (filters.subcategory && filters.subcategory !== '全部' && item.subcategory !== filters.subcategory) return false
    if (filters.campus && filters.campus !== '全部校区' && item.campus !== filters.campus) return false
    if (item.price < lower || item.price > upper) return false
    if (filters.mode && filters.mode !== '全部方式' && item.mode !== filters.mode) return false
    return true
  })

  if (filters.sort === 'priceAsc') result.sort((a, b) => a.price - b.price)
  if (filters.sort === 'priceDesc') result.sort((a, b) => b.price - a.price)
  if (filters.sort === 'popular') result.sort((a, b) => b.likes - a.likes)
  return result
}
