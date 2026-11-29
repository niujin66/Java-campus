import { describe, expect, it } from 'vitest'
import { filterListings, formatPrice, getSubcategories } from '../src/lib/catalog'
import type { Listing } from '../src/data/items'

const listings: Listing[] = [
  { id: 'a', title: 'iPad 平板', category: '数码电子', subcategory: '平板电脑', price: 560, condition: '九成新', campus: '新校区', image: '', imageTint: '#eee', seller: '甲', sellerColor: '#333', time: '1小时前', mode: '换物优先', description: '', likes: 3 },
  { id: 'b', title: '高数教材', category: '教材资料', subcategory: '公共课教材', price: 18, condition: '八成新', campus: '校本部', image: '', imageTint: '#eee', seller: '乙', sellerColor: '#333', time: '2小时前', mode: '低价转让', description: '', likes: 4 },
  { id: 'c', title: '苹果耳机', category: '数码电子', subcategory: '耳机音响', price: 120, condition: '九成新', campus: '铁道校区', image: '', imageTint: '#eee', seller: '丙', sellerColor: '#333', time: '3小时前', mode: '支持换物', description: '', likes: 1 },
]

describe('catalog filtering', () => {
  it('matches keyword and campus together', () => {
    expect(filterListings(listings, { keyword: '耳机', campus: '铁道校区' }).map(x => x.id)).toEqual(['c'])
    expect(filterListings(listings, { keyword: '耳机', campus: '新校区' })).toEqual([])
  })

  it('combines category and subcategory without leaking other categories', () => {
    expect(filterListings(listings, { category: '数码电子', subcategory: '平板电脑' }).map(x => x.id)).toEqual(['a'])
  })

  it('includes price bounds and returns empty results when no listing matches', () => {
    expect(filterListings(listings, { minPrice: 100, maxPrice: 150 }).map(x => x.id)).toEqual(['c'])
    expect(filterListings(listings, { minPrice: 700 })).toEqual([])
  })

  it('exposes precise subcategories and yuan price labels', () => {
    expect(getSubcategories('数码电子')).toContain('平板电脑')
    expect(getSubcategories('数码电子')).not.toContain('商品广场')
    expect(formatPrice(560)).toBe('¥560')
  })
})
