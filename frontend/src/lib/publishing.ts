import type { Listing, ListingMode } from '../data/items'

export interface PublishDraft {
  title: string
  category: string
  subcategory: string
  price: number | null
  description: string
  images: string[]
  condition: string
  mode: ListingMode
  wish: string
}

export interface SharedHandoff {
  campus: string
  point: string
  time: string
}

export function validateImageSelection(files: { type: string; size: number }[], existingCount: number): string | null {
  if (existingCount + files.length > 5) return '每件物品最多上传 5 张图片'
  if (files.some(file => !['image/jpeg', 'image/png', 'image/webp'].includes(file.type))) {
    return '请上传 JPG、PNG 或 WebP 格式的图片'
  }
  if (files.some(file => file.size > 2_000_000)) return '单张图片不能超过 2 MB'
  return null
}

export function validateDraft(draft: PublishDraft): string | null {
  if (draft.title.trim().length < 4) return '物品标题至少需要 4 个字'
  if (!draft.category || !draft.subcategory) return '请选择准确的物品分类'
  if (!draft.images.length || draft.images.length > 5) return '每件物品需要上传 1～5 张实拍图片'
  if (draft.price == null || String(draft.price).trim() === '' || !Number.isFinite(Number(draft.price)) || Number(draft.price) < 0) {
    return '请填写有效的参考价格'
  }
  if (draft.description.trim().length < 10) return '物品描述至少需要 10 个字'
  return null
}

export function buildPublishListings(drafts: PublishDraft[], shared: SharedHandoff, stamp: number, batch: boolean): Listing[] {
  return drafts.map((draft, index): Listing => ({
    id: `demo-${stamp}-${index + 1}`,
    title: draft.title.trim(),
    category: draft.category,
    subcategory: draft.subcategory,
    price: Number(draft.price),
    description: draft.description.trim(),
    image: draft.images[0] ?? '',
    images: [...draft.images],
    imageTint: '#eef4fc',
    seller: '我',
    sellerColor: '#d6e5fb',
    time: '刚刚',
    mode: draft.mode,
    condition: draft.condition,
    likes: 0,
    wish: draft.wish.trim(),
    campus: shared.campus,
    handoffPoint: shared.point.trim() || undefined,
    availableTime: shared.time || undefined,
    batchId: batch ? `batch-${stamp}` : undefined,
  }))
}
