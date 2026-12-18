import { describe, expect, it } from 'vitest'
import {
  buildPublishPayload,
  ITEM_CATEGORY_TREE,
  itemStatusLabel,
  itemStatusTone,
  newBatchKey,
  resolveCategoryId,
  sliceImagesByRow,
  toDateTimeLocalValue,
  toIsoLocalDateTime,
  toPublishFormData,
  type PublishRowInput,
} from '../src/api/item'

const file = (name: string) => new File([name], name, { type: 'image/jpeg' })

const row = (over: Partial<PublishRowInput> & { images: File[] }): PublishRowInput => ({
  title: '九成新无线耳机',
  categoryId: 102,
  tradeMode: 'exchange',
  listingKind: 'offer',
  allowSkill: 0,
  ...over,
})

describe('B03 manifest ↔ files 对应规则', () => {
  it('imageCount 一律由 images.length 派生，不允许调用方手写', () => {
    const { manifest, files } = buildPublishPayload({
      batchKey: '11111111-2222-3333-4444-555555555555',
      campus: '新校区',
      rows: [
        row({ title: '第一件', images: [file('a1.jpg'), file('a2.jpg')] }),
        row({ title: '第二件', images: [file('b1.jpg')] }),
        row({ title: '第三件', images: [file('c1.jpg')] }),
      ],
    })

    expect(manifest.items.map(item => item.imageCount)).toEqual([2, 1, 1])
    expect(files.map(item => item.name)).toEqual(['a1.jpg', 'a2.jpg', 'b1.jpg', 'c1.jpg'])
  })

  it('第 2 件的图不会挂到第 1 件：切片边界严格按各件张数推进', () => {
    const a = file('a.jpg')
    const b = file('b.jpg')
    const c = file('c.jpg')
    const d = file('d.jpg')

    // 用文件名比对：File 对象本身没有可枚举属性，直接 toEqual 数组会退化成人人相等
    const names = (rows: File[][]) => rows.map(group => group.map(item => item.name))
    expect(names(sliceImagesByRow([1, 2, 1], [a, b, c, d]))).toEqual([['a.jpg'], ['b.jpg', 'c.jpg'], ['d.jpg']])
    // 张数与文件数不符时宁可前端报错，也不把错位数据发出去
    expect(() => sliceImagesByRow([2, 1], [a, b, c, d])).toThrow(/总数/)
    expect(() => sliceImagesByRow([1, 1], [a, b, c])).toThrow(/总数/)
  })

  it('每件张数必须落在 1～5，0 张或 6 张直接拦下', () => {
    expect(() => sliceImagesByRow([0, 1], [file('x.jpg')])).toThrow(/1～5/)
    expect(() => sliceImagesByRow([6], Array.from({ length: 6 }, (_, i) => file(`${i}.jpg`)))).toThrow(/1～5/)
    expect(() => buildPublishPayload({ rows: [row({ images: [] })] })).toThrow(/1～5/)
  })

  it('FormData 里 manifest 是 JSON 字符串，files[] 顺序与行顺序同源', () => {
    const { manifest, files } = buildPublishPayload({
      rows: [
        row({ title: '第一件', images: [file('a1.jpg'), file('a2.jpg')] }),
        row({ title: '第二件', images: [file('b1.jpg')] }),
      ],
    })
    const form = toPublishFormData(manifest, files)

    const posted = JSON.parse(String(form.get('manifest'))) as typeof manifest
    expect(posted.items.map(item => item.imageCount)).toEqual([2, 1])
    expect(posted.items.map(item => item.title)).toEqual(['第一件', '第二件'])

    const parts = form.getAll('files[]') as File[]
    expect(parts.map(part => part.name)).toEqual(['a1.jpg', 'a2.jpg', 'b1.jpg'])
    // 逐件张数之和必须等于 part 总数（后端顺序游标切片的前提）
    expect(posted.items.reduce((sum, item) => sum + item.imageCount, 0)).toBe(parts.length)
  })
})

describe('B03 批次与时间口径', () => {
  it('批量透传 batchKey；单件强制为 null（后端单件不落 batch_key/batch_pos）', () => {
    const batch = buildPublishPayload({
      batchKey: 'abc', rows: [row({ images: [file('1.jpg')] }), row({ images: [file('2.jpg')] })],
    })
    expect(batch.manifest.batchKey).toBe('abc')

    const single = buildPublishPayload({ batchKey: 'abc', rows: [row({ images: [file('1.jpg')] })] })
    expect(single.manifest.batchKey).toBeNull()
  })

  it('wanted 必带 ISO 的 urgentUntil，offer 一律清空', () => {
    const wanted = buildPublishPayload({
      rows: [row({
        listingKind: 'wanted', urgentUntil: '2026-12-18T12:00',
        images: [file('1.jpg')],
      })],
    })
    expect(wanted.manifest.items[0].urgentUntil).toBe('2026-12-18T12:00:00')

    const offer = buildPublishPayload({
      rows: [row({ listingKind: 'offer', urgentUntil: '2026-12-18T12:00', images: [file('1.jpg')] })],
    })
    expect(offer.manifest.items[0].urgentUntil).toBeNull()
  })

  it('时间必须是 Jackson 能解析的 ISO-8601，空格写法要归一', () => {
    expect(toIsoLocalDateTime('2026-12-15T09:00')).toBe('2026-12-15T09:00:00')
    expect(toIsoLocalDateTime('2026-12-15 09:00:00')).toBe('2026-12-15T09:00:00')
    expect(toIsoLocalDateTime('')).toBeNull()
    expect(toIsoLocalDateTime(undefined)).toBeNull()
    expect(toIsoLocalDateTime('2026/12/15 09:00')).toBeNull()
  })

  it('datetime-local 取值用本地时间，不走 UTC', () => {
    expect(toDateTimeLocalValue(new Date(2026, 11, 15, 9, 5))).toBe('2026-12-15T09:05')
  })

  it('batchKey 长度不超过 char(36)', () => {
    expect(newBatchKey().length).toBeLessThanOrEqual(36)
  })
})

describe('分类与状态映射', () => {
  it('二级分类优先，无二级分类时回落到大类', () => {
    expect(resolveCategoryId('数码电子', '平板与笔记本')).toBe(101)
    expect(resolveCategoryId('教材资料', '考研真题笔记')).toBe(202)
    expect(resolveCategoryId('服饰鞋包', '')).toBe(5)
    expect(resolveCategoryId('数码电子', '不存在的细分')).toBeNull()
    expect(resolveCategoryId('不存在的分类', '')).toBeNull()
  })

  it('分类表与 sql/data.sql 的 8 大类 id 一一对应', () => {
    expect(ITEM_CATEGORY_TREE.map(node => node.id)).toEqual([1, 2, 3, 4, 5, 6, 7, 8])
    expect(ITEM_CATEGORY_TREE.flatMap(node => node.children.map(child => child.id)))
      .toEqual([101, 102, 201, 202, 301, 302, 401, 601])
  })

  it('状态标签与色调覆盖 0～4', () => {
    expect([0, 1, 2, 3, 4].map(itemStatusLabel)).toEqual(['待审核', '在售', '锁定中', '已完成', '已下架'])
    expect([0, 1, 2, 3, 4].map(itemStatusTone)).toEqual(['pending', 'on-sale', 'locked', 'done', 'off'])
    expect(itemStatusLabel(null)).toBe('未知状态')
  })
})
