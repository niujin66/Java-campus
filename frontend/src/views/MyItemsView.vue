<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  AlertTriangle, ArrowDownToLine, ArrowLeft, ChevronRight, Eye, ExternalLink,
  Loader2, MapPin, Package, Pencil, RefreshCw, Save, Trash2, X,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  deleteItem,
  fetchItemDetail,
  fetchMyItems,
  firstImage,
  formatDateTime,
  isUrgentActive,
  ITEM_CATEGORY_TREE,
  ITEM_STATUS,
  itemStatusLabel,
  itemStatusTone,
  offShelfItem,
  toIsoLocalDateTime,
  updateItem,
  type ItemListingKind,
  type ItemTradeMode,
  type ItemUpdateInput,
  type MyItemVO,
} from '../api/item'

/**
 * 页面 06「我的闲置」：走 B06 {@code GET /api/item/my}。
 *
 * <p>三条与后端强相关的展示口径：
 * <ul>
 *   <li><b>批次余量</b>：{@code batchKey + batchPos + batchRemaining}，可一键「只看本批」；</li>
 *   <li><b>锁定直达</b>：{@code lockKind / lockRefId} 直接跳对应流转单（order）或捐赠单（donation）；</li>
 *   <li><b>下架 / 删除二次确认</b>：分别走 B05 与 X02，删除是逻辑删除（库内保留 is_deleted=1）。</li>
 * </ul>
 */
const emit = defineEmits<{
  back: []
  detail: [id: number]
  order: [payload: { kind: string; refId: number | null }]
  toast: [message: string]
}>()

const PAGE_SIZE = 12
const statusTabs: Array<{ value: number | null; label: string }> = [
  { value: null, label: '全部' },
  { value: ITEM_STATUS.pending, label: '待审核' },
  { value: ITEM_STATUS.onSale, label: '在售' },
  { value: ITEM_STATUS.locked, label: '锁定中' },
  { value: ITEM_STATUS.completed, label: '已完成' },
  { value: ITEM_STATUS.offShelf, label: '已下架' },
]

const activeStatus = ref<number | null>(null)
const batchFilter = ref<string | null>(null)
const page = ref(1)
const items = ref<MyItemVO[]>([])
const total = ref(0)
const pages = ref(0)
const loading = ref(false)
const error = ref('')
const busyId = ref<number | null>(null)

/* ------------------------------ B04 行内编辑 ------------------------------ */

/** 编辑器里的当前值；与打开时的快照逐字段比对，只提交真正改动的字段。 */
interface EditValues {
  title: string
  categoryId: number | null
  tradeMode: ItemTradeMode
  listingKind: ItemListingKind
  conditionLevel: string
  price: string
  expectItem: string
  description: string
  campus: string
  tradePlace: string
  allowSkill: number
  urgentUntil: string
  pickupFrom: string
  pickupUntil: string
}

const FIELD_LABELS: Record<keyof EditValues, string> = {
  title: '标题',
  categoryId: '分类',
  tradeMode: '交易方式',
  listingKind: '物品类型',
  conditionLevel: '成色',
  price: '价格',
  expectItem: '期望交换物品',
  description: '描述',
  campus: '校区',
  tradePlace: '面交地点',
  allowSkill: '技能换物',
  urgentUntil: '加急截止时间',
  pickupFrom: '可自取起始时间',
  pickupUntil: '可自取截止时间',
}

const categoryOptions = ITEM_CATEGORY_TREE.flatMap(parent =>
  parent.children.map(child => ({ id: child.id, label: `${parent.name} / ${child.name}` })),
)

const editingId = ref<number | null>(null)
const editLoading = ref(false)
const saving = ref(false)
const editError = ref('')
const editSnapshot = ref('')
const editForm = reactive<EditValues>({
  title: '',
  categoryId: null,
  tradeMode: 'exchange',
  listingKind: 'offer',
  conditionLevel: '',
  price: '',
  expectItem: '',
  description: '',
  campus: '',
  tradePlace: '',
  allowSkill: 0,
  urgentUntil: '',
  pickupFrom: '',
  pickupUntil: '',
})

const pendingAndOnSale = computed(
  () => items.value.filter(item => item.status === ITEM_STATUS.pending || item.status === ITEM_STATUS.onSale).length,
)
const hasBatchFilter = computed(() => !!batchFilter.value)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const result = await fetchMyItems({
      status: activeStatus.value,
      batchKey: batchFilter.value,
      page: page.value,
      pageSize: PAGE_SIZE,
    })
    items.value = result.list ?? []
    total.value = result.total ?? 0
    pages.value = result.pages ?? 0
    page.value = result.page ?? page.value
  } catch (cause) {
    items.value = []
    total.value = 0
    pages.value = 0
    error.value = cause instanceof ApiError || cause instanceof Error ? cause.message : '加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

onMounted(load)

function switchStatus(value: number | null) {
  activeStatus.value = value
  page.value = 1
  void load()
}

function switchBatch(key: string | null) {
  batchFilter.value = key
  page.value = 1
  void load()
}

function goPage(next: number) {
  if (next < 1 || (pages.value > 0 && next > pages.value)) return
  page.value = next
  void load()
}

function canOffShelf(item: MyItemVO): boolean {
  // 与 ItemStateMachine 的 OFF_SHELVABLE 一致：锁定(2)、已完成(3) 不可下架
  return item.status === ITEM_STATUS.pending || item.status === ITEM_STATUS.onSale || item.status === ITEM_STATUS.offShelf
}

function canDelete(item: MyItemVO): boolean {
  return item.status === ITEM_STATUS.pending || item.status === ITEM_STATUS.onSale || item.status === ITEM_STATUS.offShelf
}

async function offShelf(item: MyItemVO) {
  if (!window.confirm(`确认下架「${item.title}」？下架后广场不再展示；下架后仍可编辑，但本模块没有「重新上架」接口，编辑不会自动恢复在售。`)) return
  busyId.value = item.id
  try {
    await offShelfItem(item.id)
    emit('toast', '已下架，广场不再展示')
    await load()
  } catch (cause) {
    emit('toast', cause instanceof ApiError || cause instanceof Error ? cause.message : '下架失败')
  } finally {
    busyId.value = null
  }
}

async function remove(item: MyItemVO) {
  if (!window.confirm(`确认删除「${item.title}」？这是逻辑删除：广场与我的闲置都不再展示，库内保留记录，且无法恢复。`)) return
  busyId.value = item.id
  try {
    await deleteItem(item.id)
    emit('toast', '已删除（逻辑删除，库内保留）')
    await load()
  } catch (cause) {
    emit('toast', cause instanceof ApiError || cause instanceof Error ? cause.message : '删除失败')
  } finally {
    busyId.value = null
  }
}

function canEdit(item: MyItemVO): boolean {
  // 与 ItemStateMachine 的 EDITABLE 一致：待审(0)、在售(1)、已下架(4)
  return item.status === ITEM_STATUS.pending || item.status === ITEM_STATUS.onSale || item.status === ITEM_STATUS.offShelf
}

/** ISO-8601 / 后端时间串 → datetime-local 的 yyyy-MM-ddTHH:mm。 */
function toLocalInput(value: string | null | undefined): string {
  if (!value) return ''
  return value.replace(' ', 'T').slice(0, 16)
}

function editCurrent(): EditValues {
  return {
    title: editForm.title.trim(),
    categoryId: editForm.categoryId,
    tradeMode: editForm.tradeMode,
    listingKind: editForm.listingKind,
    conditionLevel: editForm.conditionLevel.trim(),
    price: editForm.price.trim(),
    expectItem: editForm.expectItem.trim(),
    description: editForm.description.trim(),
    campus: editForm.campus.trim(),
    tradePlace: editForm.tradePlace.trim(),
    allowSkill: editForm.allowSkill,
    urgentUntil: editForm.urgentUntil,
    pickupFrom: editForm.pickupFrom,
    pickupUntil: editForm.pickupUntil,
  }
}

async function openEdit(item: MyItemVO) {
  if (!canEdit(item)) {
    emit('toast', '锁定中与已完成的物品不允许编辑')
    return
  }
  editError.value = ''
  editingId.value = item.id
  editLoading.value = true
  try {
    // 列表 VO 没有 description，编辑前拉一次 B07 拿完整当前值，也顺便确认归属与可见性
    const detail = await fetchItemDetail(item.id)
    editForm.title = detail.title
    editForm.categoryId = detail.categoryId
    editForm.tradeMode = detail.tradeMode
    editForm.listingKind = detail.listingKind
    editForm.conditionLevel = detail.conditionLevel ?? ''
    editForm.price = detail.price == null ? '' : String(detail.price)
    editForm.expectItem = detail.expectItem ?? ''
    editForm.description = detail.description ?? ''
    editForm.campus = detail.campus ?? ''
    editForm.tradePlace = detail.tradePlace ?? ''
    editForm.allowSkill = detail.allowSkill === 1 ? 1 : 0
    editForm.urgentUntil = toLocalInput(detail.urgentUntil)
    editForm.pickupFrom = toLocalInput(detail.pickupFrom)
    editForm.pickupUntil = toLocalInput(detail.pickupUntil)
    editSnapshot.value = JSON.stringify(editCurrent())
  } catch (cause) {
    editingId.value = null
    emit('toast', cause instanceof ApiError || cause instanceof Error ? cause.message : '读取详情失败')
  } finally {
    editLoading.value = false
  }
}

function cancelEdit() {
  editingId.value = null
  editError.value = ''
  editSnapshot.value = ''
}

/**
 * 只提交与快照不同的字段。
 *
 * <p>B04 把 {@code null} 解释为「本次不改该项」，因此空值无法用来清空已有内容；
 * 全量提交还会连带触发价格均价、加急窗口的复核，让「只想改描述」的请求被无关校验拦住。
 */
function buildPatch(): { patch: ItemUpdateInput; cleared: string[] } {
  const base = JSON.parse(editSnapshot.value) as EditValues
  const current = editCurrent()
  const patch: ItemUpdateInput = { itemId: editingId.value as number }
  const target = patch as unknown as Record<string, unknown>
  const cleared: string[] = []
  ;(Object.keys(current) as Array<keyof EditValues>).forEach(key => {
    const value = current[key]
    if (value === base[key]) return
    if (value === '' || value === null) {
      cleared.push(FIELD_LABELS[key])
      return
    }
    if (key === 'price') {
      const parsed = Number(value)
      if (!Number.isFinite(parsed)) throw new Error('价格必须是数字')
      target.price = parsed
      return
    }
    if (key === 'urgentUntil' || key === 'pickupFrom' || key === 'pickupUntil') {
      const iso = toIsoLocalDateTime(String(value))
      if (!iso) throw new Error(`${FIELD_LABELS[key]}格式不正确`)
      target[key] = iso
      return
    }
    target[key] = value
  })
  return { patch, cleared }
}

async function saveEdit() {
  editError.value = ''
  if (editForm.tradeMode === 'consign' && !editForm.price.trim()) {
    editError.value = '寄售必须填写大于 0 的价格'
    return
  }
  if (editForm.listingKind === 'wanted' && !editForm.urgentUntil) {
    editError.value = '加急求购必须填写晚于当前时间的加急截止时间'
    return
  }
  let built: { patch: ItemUpdateInput; cleared: string[] }
  try {
    built = buildPatch()
  } catch (cause) {
    editError.value = cause instanceof Error ? cause.message : '参数有误'
    return
  }
  const changedKeys = Object.keys(built.patch).filter(key => key !== 'itemId')
  if (changedKeys.length === 0) {
    editError.value = built.cleared.length
      ? `B04 不接受清空字段，请直接填写新值：${built.cleared.join('、')}`
      : '还没有修改任何字段'
    return
  }
  saving.value = true
  try {
    await updateItem(built.patch)
    emit('toast', built.cleared.length ? `已保存修改（留空未提交：${built.cleared.join('、')}）` : '已保存修改')
    cancelEdit()
    await load()
  } catch (cause) {
    editError.value = cause instanceof ApiError || cause instanceof Error ? cause.message : '保存失败'
  } finally {
    saving.value = false
  }
}

function openLock(item: MyItemVO) {
  if (!item.lockKind) return
  emit('order', { kind: item.lockKind, refId: item.lockRefId })
}

function priceText(item: MyItemVO): string {
  if (item.tradeMode === 'consign') return `¥${Number(item.price ?? 0).toFixed(2)}`
  return '以物易物'
}
</script>

<template>
  <div class="container-wide my-items-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回广场</button>
      <ChevronRight :size="14" />
      <span class="current">我的闲置</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">MY LISTINGS</span>
        <h1>我的闲置</h1>
        <p>待审与在售合计最多 10 件；锁定中的物品需先在对应流转单里处理。</p>
      </div>
      <button class="btn-outline-blue" type="button" :disabled="loading" @click="load">
        <Loader2 v-if="loading" :size="16" /><RefreshCw v-else :size="16" /> 刷新
      </button>
    </div>

    <div class="my-filter-row" role="group" aria-label="按状态筛选">
      <button
        v-for="tab in statusTabs"
        :key="String(tab.value)"
        type="button"
        :class="{ active: activeStatus === tab.value }"
        @click="switchStatus(tab.value)"
      >{{ tab.label }}</button>
      <span v-if="hasBatchFilter" class="my-batch-chip">
        只看本批：{{ batchFilter?.slice(0, 8) }}…
        <button type="button" @click="switchBatch(null)">清除</button>
      </span>
    </div>

    <div v-if="error" class="form-error" role="alert"><AlertTriangle :size="17" /> {{ error }}</div>

    <div v-if="!loading && !error && items.length === 0" class="detail-not-found">
      <Package :size="48" />
      <h2>这里还没有物品</h2>
      <p>发布后会先进入待审核，审核通过即在闲置广场展示。</p>
    </div>

    <div v-else class="my-items-grid">
      <article v-for="item in items" :key="item.id" class="my-item-card">
        <div class="my-item-cover">
          <img v-if="firstImage(item.images, item.coverUrl)" :src="firstImage(item.images, item.coverUrl)" :alt="item.title" />
          <span v-else class="my-item-cover-fallback"><Package :size="34" /></span>
          <span class="status-pill" :class="`tone-${itemStatusTone(item.status)}`">{{ itemStatusLabel(item.status) }}</span>
          <span v-if="item.listingKind === 'wanted' && isUrgentActive(item.urgentUntil)" class="urgent-pill">加急</span>
          <span v-if="item.allowSkill === 1" class="skill-pill">技能换物</span>
        </div>

        <div class="my-item-body">
          <h2 class="my-item-title">{{ item.title }}</h2>
          <div class="my-item-meta">
            <span>{{ item.categoryName || '未分类' }}</span>
            <span v-if="item.campus"><MapPin :size="13" />{{ item.campus }}</span>
            <span v-if="item.conditionLevel">{{ item.conditionLevel }}</span>
          </div>
          <div class="my-item-price-row">
            <strong class="my-item-price" :class="{ consign: item.tradeMode === 'consign' }">{{ priceText(item) }}</strong>
            <small>浏览 {{ item.viewCount ?? 0 }}</small>
          </div>
          <p class="my-item-time">发布于 {{ formatDateTime(item.createTime) || '—' }}</p>

          <p v-if="item.batchKey" class="my-item-batch">
            批次 {{ item.batchKey.slice(0, 8) }}… · 第 {{ item.batchPos }} 件
            <strong>同批在售余量 {{ item.batchRemaining ?? 0 }} 件</strong>
            <button type="button" @click="switchBatch(item.batchKey)">只看本批</button>
          </p>

          <button v-if="item.lockKind" class="my-item-lock" type="button" @click="openLock(item)">
            <ExternalLink :size="15" />
            {{ item.lockKind === 'order' ? '锁定中 · 直达流转单' : '锁定中 · 直达捐赠单' }}
            <span v-if="item.lockRefId">#{{ item.lockRefId }}</span>
          </button>

          <div class="my-item-actions">
            <button class="btn-outline-blue" type="button" @click="emit('detail', item.id)"><Eye :size="15" /> 查看详情</button>
            <button
              class="btn-outline-blue" type="button"
              :disabled="!canEdit(item) || busyId === item.id || saving"
              @click="openEdit(item)"
            ><Pencil :size="15" /> 编辑</button>
            <button
              class="btn-outline-blue" type="button"
              :disabled="!canOffShelf(item) || busyId === item.id"
              @click="offShelf(item)"
            ><ArrowDownToLine :size="15" /> 下架</button>
            <button
              class="btn-outline-blue danger" type="button"
              :disabled="!canDelete(item) || busyId === item.id"
              @click="remove(item)"
            ><Trash2 :size="15" /> 删除</button>
          </div>

          <form v-if="editingId === item.id" class="my-edit-form" @submit.prevent="saveEdit">
            <div v-if="editLoading" class="my-edit-loading"><Loader2 :size="16" /> 正在读取完整信息…</div>
            <template v-else>
              <label class="my-edit-full">标题 <span>*</span>
                <input v-model="editForm.title" type="text" minlength="4" maxlength="40" required />
                <small>4～40 字</small>
              </label>
              <label>物品分类 <span>*</span>
                <select v-model="editForm.categoryId">
                  <option v-for="option in categoryOptions" :key="option.id" :value="option.id">{{ option.label }}</option>
                </select>
              </label>
              <label>物品类型
                <select v-model="editForm.listingKind">
                  <option value="offer">出物</option>
                  <option value="wanted">加急求购</option>
                </select>
              </label>
              <label>流转方式
                <select v-model="editForm.tradeMode">
                  <option value="exchange">以物易物</option>
                  <option value="consign">寄售</option>
                </select>
                <small>{{ editForm.tradeMode === 'consign' ? '价格必须大于 0，且不超过同类近 30 天均价 3 倍' : '换物不收钱，价格仅作参考' }}</small>
              </label>
              <label>参考价（元）
                <input v-model="editForm.price" type="number" min="0" step="0.01" />
              </label>
              <label>物品品相
                <select v-model="editForm.conditionLevel">
                  <option value="">未填写</option>
                  <option>全新未拆</option><option>九成新</option><option>八成新</option><option>七成新</option><option>状态良好</option>
                </select>
              </label>
              <label v-if="editForm.listingKind === 'wanted'">加急截止时间 <span>*</span>
                <input v-model="editForm.urgentUntil" type="datetime-local" />
                <small>必须晚于当前时间</small>
              </label>
              <label>校区
                <input v-model="editForm.campus" type="text" maxlength="30" />
              </label>
              <label>面交地点
                <input v-model="editForm.tradePlace" type="text" maxlength="50" />
              </label>
              <label>可自取起始时间
                <input v-model="editForm.pickupFrom" type="datetime-local" />
              </label>
              <label>可自取截止时间
                <input v-model="editForm.pickupUntil" type="datetime-local" />
              </label>
              <label>技能换物
                <select v-model.number="editForm.allowSkill">
                  <option :value="0">不接受</option>
                  <option :value="1">接受技能换物</option>
                </select>
              </label>
              <label class="my-edit-full">期望交换物品
                <input v-model="editForm.expectItem" type="text" maxlength="100" />
              </label>
              <label class="my-edit-full">描述
                <textarea v-model="editForm.description" rows="3" maxlength="1000" />
              </label>
              <p class="my-edit-hint my-edit-full">只提交你改过的字段：B04 以「字段缺省=不改」为准，所以留空表示保持原值，无法用它清空已有内容；图片只能在发布时上传，本页不追加图片。</p>
              <p v-if="editError" class="form-error my-edit-full" role="alert"><AlertTriangle :size="16" /> {{ editError }}</p>
              <div class="my-edit-actions my-edit-full">
                <button class="btn-blue" type="submit" :disabled="saving"><Save :size="15" /> {{ saving ? '保存中…' : '保存修改' }}</button>
                <button class="btn-outline-blue" type="button" :disabled="saving" @click="cancelEdit"><X :size="15" /> 取消</button>
              </div>
            </template>
          </form>
        </div>
      </article>
    </div>

    <div v-if="!loading && items.length" class="my-pager">
      <button class="btn-outline-blue" type="button" :disabled="page <= 1" @click="goPage(page - 1)">上一页</button>
      <span>第 {{ page }} / {{ Math.max(pages, 1) }} 页 · 共 {{ total }} 件 · 本页待审+在售 {{ pendingAndOnSale }} 件</span>
      <button class="btn-outline-blue" type="button" :disabled="pages === 0 || page >= pages" @click="goPage(page + 1)">下一页</button>
    </div>
  </div>
</template>

<style scoped>
.my-items-page { padding-bottom: 56px; }
.my-filter-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 18px 0 22px; }
.my-filter-row > button {
  border: 1px solid var(--border-strong); background: var(--bg-card); color: var(--ink-secondary);
  border-radius: var(--radius-sm); padding: 7px 14px; font-size: 13px; font-weight: 700; cursor: pointer;
}
.my-filter-row > button.active { border-color: var(--blue); color: var(--blue); background: var(--blue-soft); }
.my-batch-chip {
  display: inline-flex; align-items: center; gap: 8px; margin-left: 6px;
  background: var(--blue-soft); border: 1px solid var(--blue-border); color: var(--blue);
  border-radius: var(--radius-sm); padding: 6px 10px; font-size: 12px;
}
.my-batch-chip button { border: 0; background: none; color: var(--blue); font-weight: 700; cursor: pointer; text-decoration: underline; }
.my-items-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(290px, 1fr)); gap: 20px; }
.my-item-card {
  display: flex; flex-direction: column; background: var(--bg-card);
  border: 1px solid var(--border); border-radius: var(--radius-md); overflow: hidden;
}
.my-item-cover { position: relative; aspect-ratio: 16 / 9; background: var(--bg-subtle); display: grid; place-items: center; }
.my-item-cover img { width: 100%; height: 100%; object-fit: cover; }
.my-item-cover-fallback { color: var(--ink-faint); }
.status-pill, .urgent-pill, .skill-pill {
  position: absolute; top: 10px; border-radius: var(--radius-sm); padding: 3px 9px;
  font-size: 11px; font-weight: 700; background: var(--bg-card);
}
.status-pill { left: 10px; }
.tone-pending { color: var(--amber); border: 1px solid var(--amber-border); }
.tone-on-sale { color: var(--green); border: 1px solid var(--green-border); }
.tone-locked { color: var(--purple); border: 1px solid var(--purple-border); }
.tone-done { color: var(--ink-muted); border: 1px solid var(--border-strong); }
.tone-off { color: var(--red); border: 1px solid var(--red-border); }
.urgent-pill { right: 10px; color: var(--red); border: 1px solid var(--red-border); }
.skill-pill { left: 10px; top: 40px; color: var(--purple); border: 1px solid var(--purple-border); background: var(--purple-soft); }
.my-item-body { display: flex; flex-direction: column; gap: 9px; padding: 15px 17px 17px; }
.my-item-title { font-size: 15px; margin: 0; color: var(--ink-primary); }
.my-item-meta { display: flex; flex-wrap: wrap; gap: 8px; font-size: 12px; color: var(--ink-muted); }
.my-item-meta span { display: inline-flex; align-items: center; gap: 3px; }
.my-item-price-row { display: flex; align-items: baseline; justify-content: space-between; }
.my-item-price { font-size: 19px; color: var(--ink-primary); }
.my-item-price.consign { color: var(--blue); }
.my-item-price-row small { color: var(--ink-faint); font-size: 12px; }
.my-item-time { margin: 0; font-size: 12px; color: var(--ink-faint); }
.my-item-batch {
  margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: 8px;
  background: var(--bg-subtle); border-radius: var(--radius-sm); padding: 8px 10px;
  font-size: 12px; color: var(--ink-secondary);
}
.my-item-batch strong { color: var(--blue); }
.my-item-batch button { border: 0; background: none; color: var(--blue); font-weight: 700; cursor: pointer; text-decoration: underline; }
.my-item-lock {
  display: inline-flex; align-items: center; gap: 6px; width: 100%;
  border: 1px solid var(--purple-border); background: var(--purple-soft); color: var(--purple);
  border-radius: var(--radius-sm); padding: 9px 11px; font-size: 12px; font-weight: 700; cursor: pointer;
}
.my-item-actions { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-top: 3px; }
.my-item-actions .btn-outline-blue { padding: 9px 6px; font-size: 12px; }
.my-item-actions .btn-outline-blue.danger { color: var(--red); border-color: var(--red-border); }
.my-item-actions .btn-outline-blue:disabled, .my-filter-row > button:disabled { opacity: .45; cursor: not-allowed; }
.my-pager { display: flex; align-items: center; justify-content: center; gap: 16px; margin-top: 30px; font-size: 13px; color: var(--ink-muted); }
.my-edit-form {
  display: grid; grid-template-columns: 1fr 1fr; gap: 10px 12px;
  margin-top: 6px; padding-top: 13px; border-top: 1px dashed var(--border);
}
.my-edit-form label { display: flex; flex-direction: column; gap: 5px; font-size: 12px; font-weight: 700; color: var(--ink-secondary); }
.my-edit-form label > span { color: var(--red); }
.my-edit-form input, .my-edit-form select, .my-edit-form textarea {
  border: 1px solid var(--border-strong); border-radius: var(--radius-sm); background: var(--bg-card);
  color: var(--ink-primary); padding: 8px 9px; font-size: 13px; font-weight: 400; font-family: inherit;
}
.my-edit-form textarea { resize: vertical; }
.my-edit-form small { font-weight: 400; color: var(--ink-faint); }
.my-edit-full { grid-column: 1 / -1; }
.my-edit-hint { margin: 2px 0 0; font-size: 12px; font-weight: 400; color: var(--ink-muted); line-height: 1.6; }
.my-edit-loading { grid-column: 1 / -1; display: flex; align-items: center; gap: 7px; font-size: 12px; color: var(--ink-muted); }
.my-edit-actions { display: flex; gap: 8px; }
.my-edit-actions .btn-blue, .my-edit-actions .btn-outline-blue {
  display: inline-flex; align-items: center; gap: 6px; padding: 9px 14px; font-size: 13px;
}
@media (max-width: 560px) {
  .my-edit-form { grid-template-columns: 1fr; }
}
@media (max-width: 640px) {
  .my-item-actions { flex-direction: column; }
}
</style>
