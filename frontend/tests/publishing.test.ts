import { describe, expect, it } from 'vitest'
import { buildPublishListings, validateDraft, validateImageSelection, type PublishDraft } from '../src/lib/publishing'

const validDraft: PublishDraft = {
  title: '九成新无线耳机',
  category: '数码电子',
  subcategory: '耳机音响',
  price: 120,
  description: '自用半年，功能正常，附原装收纳盒。',
  images: ['data:image/png;base64,one', 'data:image/png;base64,two'],
  condition: '九成新',
  mode: '低价转让',
  wish: '',
}

describe('publish photos', () => {
  it('allows five supported images up to and including 2MB', () => {
    expect(validateImageSelection([{ type: 'image/png', size: 2_000_000 }], 4)).toBeNull()
  })

  it('rejects oversized photos, unsupported formats and a sixth image', () => {
    expect(validateImageSelection([{ type: 'image/jpeg', size: 2_000_001 }], 0)).toMatch(/2 MB/)
    expect(validateImageSelection([{ type: 'image/gif', size: 500 }], 0)).toMatch(/JPG/)
    expect(validateImageSelection([{ type: 'image/webp', size: 800 }], 5)).toMatch(/5 张/)
  })
})

describe('publish item validation', () => {
  it('requires a clear title, category, image and description', () => {
    expect(validateDraft({ ...validDraft, title: '书' })).toMatch(/标题/)
    expect(validateDraft({ ...validDraft, subcategory: '' })).toMatch(/分类/)
    expect(validateDraft({ ...validDraft, images: [] })).toMatch(/图片/)
    expect(validateDraft({ ...validDraft, description: '很新' })).toMatch(/描述/)
  })

  it('accepts zero-yuan donation and rejects negative or missing price', () => {
    expect(validateDraft({ ...validDraft, price: 0 })).toBeNull()
    expect(validateDraft({ ...validDraft, price: -5 })).toMatch(/价格/)
    expect(validateDraft({ ...validDraft, price: null })).toMatch(/价格/)
    expect(validateDraft({ ...validDraft, price: '' as unknown as number })).toMatch(/价格/)
  })
})

describe('batch publishing', () => {
  it('creates distinct item IDs with shared batch and handoff, preserving individual prices and photos', () => {
    const items = buildPublishListings(
      [validDraft, { ...validDraft, title: '宿舍护眼台灯', price: 32, images: ['data:image/png;base64,lamp'] }],
      { campus: '新校区', point: '图书馆正门', time: '周末 14:00–18:00' },
      123456,
      true,
    )
    expect(items.map(x => x.id)).toEqual(['demo-123456-1', 'demo-123456-2'])
    expect(items.map(x => x.price)).toEqual([120, 32])
    expect(items[0].images).toHaveLength(2)
    expect(items[1].image).toBe('data:image/png;base64,lamp')
    expect(items.map(x => x.batchId)).toEqual(['batch-123456', 'batch-123456'])
    expect(items[1].handoffPoint).toBe('图书馆正门')
  })

  it('does not attach a batch ID to a single published item', () => {
    const items = buildPublishListings([validDraft], { campus: '校本部', point: '', time: '' }, 99, false)
    expect(items).toHaveLength(1)
    expect(items[0].batchId).toBeUndefined()
  })
})
