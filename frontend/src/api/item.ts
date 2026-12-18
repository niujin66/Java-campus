import { apiGet, apiPost } from './http'

/**
 * 「闲置物品发布与管理」前端接口层（B03～B07、X02）。
 *
 * <h2>这一层唯一必须做对的事：manifest 与 files[] 的对应</h2>
 * 后端 {@code ItemService.doPublish} 用「顺序游标」把扁平的 {@code files[]} 按每行
 * {@code imageCount} 切片（第 i 件取 files[cursor, cursor+imageCount_i)）。因此：
 * <ul>
 *   <li>{@code imageCount} 在这里<b>由 {@code row.images.length} 派生</b>，绝不接受调用方手写——
 *       只要张数是算出来的，就不可能出现「声明 2 张、实际传 3 张」这类错位；</li>
 *   <li>{@code files[]} 的 append 顺序固定为 <b>行顺序 × 行内图片顺序</b>，
 *       与 manifest.items 的顺序同源（同一个 {@code rows} 数组）；</li>
 *   <li>{@link sliceImagesByRow} 作为最后一道 tripwire，切片结果与原始扁平数组逐项比对，
 *       一旦不一致立刻抛错，绝不把错位的数据发到后端。</li>
 * </ul>
 *
 * <h2>时间格式</h2>
 * 后端没有为 {@code LocalDateTime} 注册自定义反序列化（{@code spring.jackson.date-format}
 * 只作用于 {@code java.util.Date}），所以时间<b>必须</b>用 ISO-8601（{@code 2026-12-14T09:00:00}）。
 * 用 {@code "2026-12-14 09:00:00"} 会被 Jackson 判为不可解析 → 1001。
 * 统一经 {@link toIsoLocalDateTime} 转换。
 */

/* ============================== 后端枚举 ============================== */

/** 流转方式，对应 {@code item.trade_mode}。 */
export type ItemTradeMode = 'exchange' | 'consign'
/** 发布类型，对应 {@code item.listing_kind}：offer 出物 / wanted 加急收。 */
export type ItemListingKind = 'offer' | 'wanted'
/** 是否接受技能换物，对应 {@code item.allow_skill}。 */
export type AllowSkill = 0 | 1

/** 物品状态，对应 {@code item.status}。 */
export const ITEM_STATUS = {
  pending: 0,
  onSale: 1,
  locked: 2,
  completed: 3,
  offShelf: 4,
} as const

export type ItemStatusTone = 'pending' | 'on-sale' | 'locked' | 'done' | 'off'

export function itemStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case ITEM_STATUS.pending: return '待审核'
    case ITEM_STATUS.onSale: return '在售'
    case ITEM_STATUS.locked: return '锁定中'
    case ITEM_STATUS.completed: return '已完成'
    case ITEM_STATUS.offShelf: return '已下架'
    default: return '未知状态'
  }
}

export function itemStatusTone(status: number | null | undefined): ItemStatusTone {
  switch (status) {
    case ITEM_STATUS.pending: return 'pending'
    case ITEM_STATUS.onSale: return 'on-sale'
    case ITEM_STATUS.locked: return 'locked'
    case ITEM_STATUS.completed: return 'done'
    default: return 'off'
  }
}

/* ============================== 出参 VO ============================== */

/** B06 列表出参（对齐 {@code com.csu.loop.vo.MyItemVO}，已脱敏）。 */
export interface MyItemVO {
  id: number
  title: string
  categoryId: number | null
  categoryName: string | null
  conditionLevel: string | null
  tradeMode: ItemTradeMode
  price: number | null
  expectItem: string | null
  campus: string | null
  tradePlace: string | null
  coverUrl: string | null
  status: number
  viewCount: number | null
  listingKind: ItemListingKind
  urgentUntil: string | null
  batchKey: string | null
  batchPos: number | null
  pickupFrom: string | null
  pickupUntil: string | null
  allowSkill: number
  lockKind: string | null
  lockRefId: number | null
  createTime: string | null
  updateTime: string | null
  images: string[] | null
  batchRemaining: number | null
}

/** B07 详情出参（对齐 {@code com.csu.loop.vo.ItemDetailVO}，含发布人脱敏信息）。 */
export interface ItemDetailVO {
  id: number
  ownerId: number
  title: string
  categoryId: number | null
  categoryName: string | null
  conditionLevel: string | null
  tradeMode: ItemTradeMode
  expectItem: string | null
  price: number | null
  campus: string | null
  tradePlace: string | null
  description: string | null
  coverUrl: string | null
  status: number
  viewCount: number | null
  createTime: string | null
  updateTime: string | null
  listingKind: ItemListingKind
  urgentUntil: string | null
  batchKey: string | null
  batchPos: number | null
  pickupFrom: string | null
  pickupUntil: string | null
  allowSkill: number
  lockKind: string | null
  lockRefId: number | null
  ownerName: string | null
  ownerCredit: number | null
  ownerCampus: string | null
  ownerCollege: string | null
  images: string[] | null
  batchRemaining: number | null
  mine: boolean | null
}

/** 统一分页出参（对齐 {@code com.csu.loop.vo.PageResult}）。 */
export interface PageResultVO<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

/* ========================= 分类（真源：sql/data.sql）========================= */

/**
 * 分类与 id 的映射表，逐字对齐 {@code sql/data.sql} 的 category 初始化数据。
 *
 * <p>模块（八）的 {@code GET /api/item/categories} 尚未实现，而 B03 要求
 * {@code categoryId} 是 {@code is_show=1} 的有效分类，所以这里先内置一份只读映射。
 * 等分类接口上线后，把本常量换成接口结果即可（消费方签名不变）。
 */
export interface ItemCategoryNode {
  id: number
  name: string
  children: Array<{ id: number; name: string }>
}

export const ITEM_CATEGORY_TREE: ItemCategoryNode[] = [
  { id: 1, name: '数码电子', children: [{ id: 101, name: '平板与笔记本' }, { id: 102, name: '摄影与外设' }] },
  { id: 2, name: '教材资料', children: [{ id: 201, name: '公共课教材' }, { id: 202, name: '考研真题笔记' }] },
  { id: 3, name: '宿舍生活', children: [{ id: 301, name: '台灯与小家电' }, { id: 302, name: '收纳与日用' }] },
  { id: 4, name: '运动户外', children: [{ id: 401, name: '球拍与健身' }] },
  { id: 5, name: '服饰鞋包', children: [] },
  { id: 6, name: '出行交通', children: [{ id: 601, name: '校园单车配件' }] },
  { id: 7, name: '文创娱乐', children: [] },
  { id: 8, name: '其他闲置', children: [] },
]

/** 大类名 → 节点。 */
export function findCategoryNode(topName: string): ItemCategoryNode | undefined {
  return ITEM_CATEGORY_TREE.find(node => node.name === topName)
}

/**
 * 解析最终提交给后端的 {@code categoryId}：
 * 优先取二级分类 id；该大类没有二级分类时（如「服饰鞋包」）回落到大类 id。
 */
export function resolveCategoryId(topName: string, subName?: string | null): number | null {
  const node = findCategoryNode(topName)
  if (!node) return null
  const sub = subName ? node.children.find(child => child.name === subName) : undefined
  return sub ? sub.id : (node.children.length === 0 ? node.id : null)
}

/* ========================= B03 入参（manifest）========================= */

export interface ItemManifestRowPayload {
  title: string
  categoryId: number
  conditionLevel: string | null
  tradeMode: ItemTradeMode
  expectItem: string | null
  price: number | null
  description: string | null
  /** 本行占用的图片张数；由 images.length 派生，不接受手工填写。 */
  imageCount: number
  listingKind: ItemListingKind
  urgentUntil: string | null
  allowSkill: AllowSkill
}

export interface ItemManifestPayload {
  /** 批量发布时必填；单件发布固定为 null（后端单件不落 batch_key/batch_pos）。 */
  batchKey: string | null
  campus: string | null
  tradePlace: string | null
  pickupFrom: string | null
  pickupUntil: string | null
  items: ItemManifestRowPayload[]
}

/** 单行输入：图片以 File 形态随行携带，保证「行 ↔ 图」在数据模型上就绑定。 */
export interface PublishRowInput {
  title: string
  categoryId: number
  tradeMode: ItemTradeMode
  listingKind: ItemListingKind
  images: File[]
  price?: number | null
  conditionLevel?: string | null
  description?: string | null
  expectItem?: string | null
  allowSkill?: AllowSkill
  urgentUntil?: string | null
}

export interface PublishBatchInput {
  rows: PublishRowInput[]
  batchKey?: string | null
  campus?: string | null
  tradePlace?: string | null
  pickupFrom?: string | null
  pickupUntil?: string | null
}

/** B04 入参：白名单字段 + 增量追加图片路径。 */
export interface ItemUpdateInput {
  itemId: number
  title?: string
  categoryId?: number
  conditionLevel?: string
  tradeMode?: ItemTradeMode
  expectItem?: string
  price?: number
  campus?: string
  tradePlace?: string
  description?: string
  listingKind?: ItemListingKind
  urgentUntil?: string
  pickupFrom?: string
  pickupUntil?: string
  allowSkill?: AllowSkill
  imageUrls?: string[]
}

/** manifest / files 对应关系被破坏时抛出；消息直接展示给用户。 */
export class ItemPayloadError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'ItemPayloadError'
  }
}

/* ============================== 纯函数核心 ============================== */

const MIN_ROW_IMAGES = 1
const MAX_ROW_IMAGES = 5
const MAX_BATCH_ITEMS = 10

/**
 * 按每行声明的张数把扁平文件数组切成「逐件」二维数组（后端切片的镜像实现）。
 *
 * <p>切完后再把结果拍平与原数组逐项比对：位置或数量任何一处不一致都抛
 * {@link ItemPayloadError}，宁可前端报错也不让错位的图片落到后端。
 */
export function sliceImagesByRow(imageCounts: number[], files: File[]): File[][] {
  imageCounts.forEach((count, index) => {
    if (!Number.isInteger(count) || count < MIN_ROW_IMAGES || count > MAX_ROW_IMAGES) {
      throw new ItemPayloadError(`第 ${index + 1} 件物品需 ${MIN_ROW_IMAGES}～${MAX_ROW_IMAGES} 张实拍图，当前 ${count} 张`)
    }
  })
  const declared = imageCounts.reduce((sum, count) => sum + count, 0)
  if (declared !== files.length) {
    throw new ItemPayloadError(`各件声明的图片总数（${declared}）与待上传文件数（${files.length}）不一致`)
  }

  const rows: File[][] = []
  let cursor = 0
  for (const count of imageCounts) {
    rows.push(files.slice(cursor, cursor + count))
    cursor += count
  }
  // tripwire：切片结果必须与原数组逐项同一，否则说明切片规则与约定漂移了
  const flattened = rows.flat()
  const identical = flattened.length === files.length && flattened.every((file, index) => file === files[index])
  if (!identical) {
    throw new ItemPayloadError('图片与物品的对应关系校验失败，请重新选择图片后再试')
  }
  return rows
}

/**
 * 由「逐行携带 File 的输入」派生出 manifest 与扁平 files[]。
 *
 * <p>{@code imageCount} 一律写成 {@code row.images.length}——这是「第 2 件的图不会挂到第 1 件」
 * 在类型与数据层面的保证，而不是靠调用方自觉。
 */
export function buildPublishPayload(input: PublishBatchInput): { manifest: ItemManifestPayload; files: File[] } {
  const rows = input.rows ?? []
  if (rows.length === 0) {
    throw new ItemPayloadError('请至少填写 1 件物品')
  }
  if (rows.length > MAX_BATCH_ITEMS) {
    throw new ItemPayloadError(`单次最多发布 ${MAX_BATCH_ITEMS} 件物品，当前 ${rows.length} 件`)
  }

  const items: ItemManifestRowPayload[] = rows.map(row => ({
    title: row.title.trim(),
    categoryId: row.categoryId,
    conditionLevel: row.conditionLevel?.trim() || null,
    tradeMode: row.tradeMode,
    expectItem: row.expectItem?.trim() || null,
    price: typeof row.price === 'number' && Number.isFinite(row.price) ? row.price : null,
    description: row.description?.trim() || null,
    imageCount: row.images.length,
    listingKind: row.listingKind,
    urgentUntil: row.listingKind === 'wanted' ? toIsoLocalDateTime(row.urgentUntil) : null,
    allowSkill: row.allowSkill ?? 0,
  }))

  const files = rows.flatMap(row => row.images)
  // 先切一遍做对账（抛错即不发请求），切出来的二维结构不参与后续流程，只做校验
  sliceImagesByRow(items.map(item => item.imageCount), files)

  const batch = items.length > 1
  return {
    manifest: {
      batchKey: batch ? (input.batchKey ?? null) : null,
      campus: input.campus?.trim() || null,
      tradePlace: input.tradePlace?.trim() || null,
      pickupFrom: toIsoLocalDateTime(input.pickupFrom),
      pickupUntil: toIsoLocalDateTime(input.pickupUntil),
      items,
    },
    files,
  }
}

/**
 * manifest + files[] → multipart FormData。
 *
 * <p>part 名同时给出 {@code files[]}（与接口手册一致；后端兼容 {@code files}）。
 * append 顺序严格等于 {@code files} 数组顺序，也就是「行顺序 × 行内顺序」。
 */
export function toPublishFormData(manifest: ItemManifestPayload, files: File[]): FormData {
  const form = new FormData()
  form.append('manifest', JSON.stringify(manifest))
  files.forEach(file => form.append('files[]', file, file.name))
  return form
}

/** {@code datetime-local} 值（{@code 2026-12-14T09:00}）→ 后端可解析的 ISO-8601。 */
export function toIsoLocalDateTime(value: string | null | undefined): string | null {
  if (!value) return null
  const text = value.trim().replace(' ', 'T')
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(text)) return null
  return text.length === 16 ? `${text}:00` : text
}

/** {@code datetime-local} 输入框需要的本地时间串（不能用 toISOString，那是 UTC）。 */
export function toDateTimeLocalValue(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** 生成批次标识（{@code char(36)}，UUID 恰好 36 字符）。 */
export function newBatchKey(): string {
  const holder = globalThis.crypto
  if (holder && typeof holder.randomUUID === 'function') {
    return holder.randomUUID()
  }
  const random = Math.random().toString(36).slice(2, 10)
  return `b${Date.now().toString(36)}${random}`.slice(0, 36)
}

/* ============================== 接口封装 ============================== */

/** B03 {@code POST /api/item/publish}：multipart 提交 manifest + files[]，返回 itemIds。 */
export function publishItems(input: PublishBatchInput): Promise<number[]> {
  const { manifest, files } = buildPublishPayload(input)
  return apiPost<number[]>('/item/publish', toPublishFormData(manifest, files))
}

/** B04 {@code POST /api/item/update}：白名单字段更新，返回 itemId。 */
export function updateItem(input: ItemUpdateInput): Promise<number> {
  return apiPost<number>('/item/update', input)
}

/** B05 {@code POST /api/item/offShelf}：status → 4。 */
export function offShelfItem(itemId: number): Promise<number> {
  return apiPost<number>('/item/offShelf', { itemId })
}

/** X02 {@code POST /api/item/delete}：逻辑删除（is_deleted → 1）。 */
export function deleteItem(itemId: number): Promise<number> {
  return apiPost<number>('/item/delete', { itemId })
}

/** B06 {@code GET /api/item/my}：按 status / batchKey 分页（默认 12，上限 100）。 */
export function fetchMyItems(params: {
  status?: number | null
  batchKey?: string | null
  page?: number
  pageSize?: number
} = {}): Promise<PageResultVO<MyItemVO>> {
  const query: Record<string, string | number> = {
    page: params.page && params.page > 0 ? params.page : 1,
    pageSize: params.pageSize && params.pageSize > 0 ? Math.min(params.pageSize, 100) : 12,
  }
  if (params.status !== null && params.status !== undefined) query.status = params.status
  if (params.batchKey) query.batchKey = params.batchKey
  return apiGet<PageResultVO<MyItemVO>>('/item/my', { params: query })
}

/** B07 {@code GET /api/item/detail}：公开可读。 */
export function fetchItemDetail(id: number): Promise<ItemDetailVO> {
  return apiGet<ItemDetailVO>('/item/detail', { params: { id } })
}

/* ============================== 展示小工具 ============================== */

/** 后端返回的相对路径（/upload/item/...）直接用作 img src；空值给空串方便 v-if。 */
export function firstImage(images: string[] | null | undefined, coverUrl?: string | null): string {
  const list = (images ?? []).filter(item => !!item)
  if (list.length > 0) return list[0]
  return coverUrl ?? ''
}

/** ISO-8601 → 展示用「12-14 09:00」；解析失败原样返回。 */
export function formatDateTime(value: string | null | undefined): string {
  if (!value) return ''
  const text = value.replace('T', ' ')
  const match = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})/.exec(text)
  if (!match) return value
  return `${match[2]}-${match[3]} ${match[4]}:${match[5]}`
}

/** 加急窗口是否仍然有效（用于「加急中」标识）。 */
export function isUrgentActive(urgentUntil: string | null | undefined, now: Date = new Date()): boolean {
  if (!urgentUntil) return false
  const parsed = Date.parse(urgentUntil.replace(' ', 'T'))
  return Number.isFinite(parsed) && parsed > now.getTime()
}
