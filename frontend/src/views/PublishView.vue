<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { AlertTriangle, ArrowLeft, Check, ChevronRight, ImagePlus, Info, Loader2, MapPin, Plus, Trash2, UploadCloud } from 'lucide-vue-next'
import { campuses, type ListingMode } from '../data/items'
import { useAuthStore } from '../stores/auth'
import { validateDraft, validateImageSelection, type PublishDraft } from '../lib/publishing'
import { ApiError } from '../api/http'
import {
  ITEM_CATEGORY_TREE,
  newBatchKey,
  publishItems,
  resolveCategoryId,
  toDateTimeLocalValue,
  toIsoLocalDateTime,
  type AllowSkill,
  type ItemListingKind,
  type ItemTradeMode,
  type PublishRowInput,
} from '../api/item'

const emit = defineEmits<{ back: []; published: [count: number] }>()
const auth = useAuthStore()

/** UI 标签 → 后端枚举的唯一映射口（trade_mode / allow_skill）。 */
const MODE_MAP: Record<ListingMode, { tradeMode: ItemTradeMode; allowSkill: AllowSkill }> = {
  换物优先: { tradeMode: 'exchange', allowSkill: 0 },
  低价转让: { tradeMode: 'consign', allowSkill: 0 },
  支持换物: { tradeMode: 'exchange', allowSkill: 1 },
  技能换物: { tradeMode: 'exchange', allowSkill: 1 },
}
const modes: ListingMode[] = ['换物优先', '低价转让', '支持换物', '技能换物']
const listingKinds: Array<{ value: ItemListingKind; label: string; hint: string }> = [
  { value: 'offer', label: '出物', hint: '我有多余的东西要出手' },
  { value: 'wanted', label: '加急收', hint: '我急着求购某件物品' },
]

/**
 * 本地草稿 = 既有 UI 草稿 + 两个后端必需字段：
 * files 与 images 一一对应地同步增删，提交时 imageCount 由 files.length 派生。
 */
interface Draft extends PublishDraft {
  files: File[]
  listingKind: ItemListingKind
  urgentUntil: string
}

const batchMode = ref(false)
const campus = ref('新校区')
const handoffPoint = ref('')
const pickupFrom = ref(defaultPickupFrom())
const pickupUntil = ref(defaultPickupUntil())
const error = ref('')
const errorIndex = ref<number | null>(null)
const submitting = ref(false)
const createdIds = ref<number[]>([])
/** 批次标识在一次批量提交内保持稳定：重试命中后端幂等，不会产生第二份物品。 */
const batchKey = ref<string | null>(null)

function defaultPickupFrom(): string {
  const date = new Date()
  date.setDate(date.getDate() + 1)
  date.setHours(9, 0, 0, 0)
  return toDateTimeLocalValue(date)
}

function defaultPickupUntil(): string {
  const date = new Date()
  date.setDate(date.getDate() + 7)
  date.setHours(21, 0, 0, 0)
  return toDateTimeLocalValue(date)
}

function makeDraft(): Draft {
  return {
    title: '', category: '', subcategory: '', price: null,
    description: '', images: [], condition: '九成新',
    mode: '换物优先', wish: '',
    files: [], listingKind: 'offer', urgentUntil: '',
  }
}

const drafts = ref<Draft[]>([makeDraft()])
const visibleDrafts = computed(() => batchMode.value ? drafts.value : drafts.value.slice(0, 1))
const firstDraft = computed(() => drafts.value[0])
const previewTotal = computed(() => visibleDrafts.value.reduce((sum, item) => sum + (Number(item.price) || 0), 0))
const previewImageCount = computed(() => visibleDrafts.value.reduce((sum, item) => sum + item.files.length, 0))
const creditBlocked = computed(() => auth.user?.creditScore != null && auth.user.creditScore < 60)

function subcategoriesOf(category: string): string[] {
  return ITEM_CATEGORY_TREE.find(node => node.name === category)?.children.map(child => child.name) ?? []
}

/** 大类没有二级分类时（服饰鞋包 / 文创娱乐 / 其他闲置）按大类发布，避免选不出细分。 */
function selectCategory(draft: Draft) {
  draft.subcategory = subcategoriesOf(draft.category)[0] ?? draft.category
  clearError()
}

function switchMode(next: boolean) {
  if (next && drafts.value.length === 1) drafts.value.push(makeDraft())
  batchMode.value = next
  batchKey.value = null
  createdIds.value = []
  clearError()
}

function addDraft() {
  if (drafts.value.length >= 10) return
  drafts.value.push(makeDraft())
  batchKey.value = null
}

function removeDraft(index: number) {
  if (index < 1) return
  drafts.value.splice(index, 1)
  batchKey.value = null
  clearError()
}

function clearError() {
  error.value = ''
  errorIndex.value = null
}

function showError(message: string, index: number) {
  error.value = message
  errorIndex.value = index
  const target = index >= 0 && index < visibleDrafts.value.length ? `publish-item-${index}` : 'shared-handoff'
  nextTick(() => document.getElementById(target)?.scrollIntoView({ behavior: 'smooth', block: 'center' }))
}

/** 后端错误消息带「第 N 件物品：」前缀，据此把错误定位到具体那张卡片。 */
function locateError(message: string) {
  const match = /第\s*(\d+)\s*件物品[：:]\s*/.exec(message)
  if (!match) {
    showError(message, -1)
    return
  }
  const index = Number(match[1]) - 1
  showError(message.replace(match[0], ''), index)
}

function readPhoto(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result ?? ''))
    reader.onerror = () => reject(new Error('图片读取失败，请重试'))
    reader.readAsDataURL(file)
  })
}

async function onUpload(event: Event, index: number) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (!files.length) return
  const draft = drafts.value[index]
  const issue = validateImageSelection(files, draft.images.length)
  if (issue) return showError(issue, index)

  try {
    const photos = await Promise.all(files.map(readPhoto))
    // 预览串与实际 File 同步入列：顺序即提交顺序，一一对应
    draft.images.push(...photos)
    draft.files.push(...files)
    clearError()
  } catch {
    showError('图片读取失败，请重新选择', index)
  }
}

function removePhoto(index: number, photoIndex: number) {
  const draft = drafts.value[index]
  draft.images.splice(photoIndex, 1)
  draft.files.splice(photoIndex, 1)
  clearError()
}

/** 逐行前置校验，返回是否有问题（错误已就地定位）。 */
function checkDraft(draft: Draft, index: number): boolean {
  const issue = validateDraft(draft)
  if (issue) {
    showError(issue, index)
    return false
  }
  const { tradeMode } = MODE_MAP[draft.mode]
  if (tradeMode === 'consign' && !(Number(draft.price) > 0)) {
    showError('寄售价格必须大于 0', index)
    return false
  }
  if (draft.listingKind === 'wanted') {
    const until = toIsoLocalDateTime(draft.urgentUntil)
    if (!until) {
      showError('加急求购必须填写加急截止时间', index)
      return false
    }
    if (!(Date.parse(until) > Date.now())) {
      showError('加急截止时间必须晚于当前时间', index)
      return false
    }
  }
  if (resolveCategoryId(draft.category, draft.subcategory) == null) {
    showError('请选择准确的物品分类', index)
    return false
  }
  return true
}

async function submit() {
  clearError()
  createdIds.value = []
  if (submitting.value) return

  for (const [index, draft] of visibleDrafts.value.entries()) {
    if (!checkDraft(draft, index)) return
  }
  if (!campus.value) return showError('请选择所在校区', -1)
  if (creditBlocked.value) return showError('诚信分低于 60 分，暂不能发布闲置', -1)

  const rows: PublishRowInput[] = visibleDrafts.value.map(draft => {
    const mapped = MODE_MAP[draft.mode]
    return {
      title: draft.title,
      // 前置校验已保证非空
      categoryId: resolveCategoryId(draft.category, draft.subcategory) as number,
      tradeMode: mapped.tradeMode,
      allowSkill: mapped.allowSkill,
      listingKind: draft.listingKind,
      urgentUntil: draft.urgentUntil,
      price: Number(draft.price),
      conditionLevel: draft.condition,
      description: draft.description,
      expectItem: draft.wish,
      images: [...draft.files],
    }
  })

  if (batchMode.value && !batchKey.value) batchKey.value = newBatchKey()

  submitting.value = true
  try {
    const ids = await publishItems({
      rows,
      batchKey: batchMode.value ? batchKey.value : null,
      campus: campus.value,
      tradePlace: handoffPoint.value,
      pickupFrom: pickupFrom.value,
      pickupUntil: pickupUntil.value,
    })
    createdIds.value = ids
    batchKey.value = null
  } catch (cause) {
    locateError(cause instanceof ApiError || cause instanceof Error ? cause.message : '发布失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function resetAfterPublish() {
  drafts.value = [makeDraft()]
  batchMode.value = false
  handoffPoint.value = ''
  createdIds.value = []
  clearError()
}
</script>

<template>
  <div class="container-wide publish-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回广场</button>
      <ChevronRight :size="14" />
      <span class="current">发布闲置</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">LIST YOUR THINGS</span>
        <h1>发布闲置，让好物继续流转。</h1>
        <p>写清楚标题、品相和价格，同校同学更容易找到你。</p>
      </div>
      <span class="publish-status"><Check :size="16" /> 已接入 B03 真实发布接口 · 提交后进入待审核</span>
    </div>

    <div v-if="creditBlocked" class="form-error" role="alert">
      <AlertTriangle :size="17" /> 你的诚信分低于 60 分，暂不能发布闲置；请先完成履约或联系管理员。
    </div>

    <div v-if="createdIds.length" class="form-card" role="status">
      <div class="form-section-title">
        <div>
          <h2>已提交 {{ createdIds.length }} 件，等待审核</h2>
          <p>物品编号：{{ createdIds.map(id => `#${id}`).join('、') }}。审核通过后会在闲置广场展示。</p>
        </div>
      </div>
      <div class="form-submit-actions">
        <button class="btn-outline-blue" type="button" @click="resetAfterPublish">继续发布</button>
        <button class="btn-blue" type="button" @click="emit('published', createdIds.length)">去我的闲置查看</button>
      </div>
    </div>

    <div class="publish-mode-switch" role="group" aria-label="发布模式">
      <button type="button" :class="{ active: !batchMode }" :aria-pressed="!batchMode" @click="switchMode(false)">单件发布</button>
      <button type="button" :class="{ active: batchMode }" :aria-pressed="batchMode" @click="switchMode(true)">批量发布</button>
      <span>毕业清宿舍？使用批量模式，一次发布 2～10 件物品，共用交接信息。</span>
    </div>

    <div class="publish-grid">
      <form class="publish-form" @submit.prevent="submit">
        <section
          v-for="(draft, index) in visibleDrafts"
          :id="`publish-item-${index}`"
          :key="index"
          class="form-card draft-card"
        >
          <div class="draft-heading">
            <div><span class="section-eyebrow">ITEM {{ String(index + 1).padStart(2, '0') }}</span><h2>第 {{ index + 1 }} 件物品</h2></div>
            <button v-if="batchMode && index > 0" type="button" class="remove-draft" @click="removeDraft(index)"><Trash2 :size="16" /> 移除这件</button>
          </div>
          <div v-if="error && errorIndex === index" class="form-error" role="alert"><Info :size="17" /> {{ error }}</div>

          <div class="field title-field">
            <label :for="`itemTitle-${index}`">物品标题 <span>*</span></label>
            <input :id="`itemTitle-${index}`" v-model="draft.title" maxlength="40" autocomplete="off" placeholder="例如：iPad Air 5 64G 星光色 · 九成新" />
            <small>这是广场商品卡片上的标题，尽量写明品牌、型号和特点（{{ draft.title.length }}/40，需 4～40 字）</small>
          </div>

          <div class="field">
            <label>发布类型 <span>*</span></label>
            <div class="mode-select-grid">
              <button
                v-for="kind in listingKinds"
                :key="kind.value"
                type="button"
                :class="{ selected: draft.listingKind === kind.value }"
                @click="draft.listingKind = kind.value; clearError()"
              >
                <strong>{{ kind.label }}</strong><Check v-if="draft.listingKind === kind.value" :size="15" />
              </button>
            </div>
            <small>{{ listingKinds.find(kind => kind.value === draft.listingKind)?.hint }}</small>
          </div>

          <div v-if="draft.listingKind === 'wanted'" class="field">
            <label :for="`urgentUntil-${index}`">加急截止时间 <span>*</span></label>
            <input :id="`urgentUntil-${index}`" v-model="draft.urgentUntil" type="datetime-local" />
            <small>加急收必须填写晚于当前时间的截止时刻，过期后会自动从加急专区摘除。</small>
          </div>

          <div class="field-row">
            <div class="field">
              <label :for="`category-${index}`">物品分类 <span>*</span></label>
              <select :id="`category-${index}`" v-model="draft.category" @change="selectCategory(draft)">
                <option value="" disabled>选择物品大类</option>
                <option v-for="cat in ITEM_CATEGORY_TREE" :key="cat.id" :value="cat.name">{{ cat.name }}</option>
              </select>
            </div>
            <div class="field">
              <label :for="`subcategory-${index}`">细分类目 <span>*</span></label>
              <select :id="`subcategory-${index}`" v-model="draft.subcategory" :disabled="!draft.category" @change="clearError()">
                <option value="" disabled>选择细分类目</option>
                <option v-for="sub in subcategoriesOf(draft.category)" :key="sub" :value="sub">{{ sub }}</option>
              </select>
              <small v-if="draft.category && !subcategoriesOf(draft.category).length">该大类暂无细分，按大类发布。</small>
            </div>
          </div>

          <div class="field">
            <label>流转方式 <span>*</span></label>
            <div class="mode-select-grid">
              <button v-for="value in modes" :key="value" type="button" :class="{ selected: draft.mode === value }" @click="draft.mode = value; clearError()">
                <strong>{{ value }}</strong><Check v-if="draft.mode === value" :size="15" />
              </button>
            </div>
            <small>{{ MODE_MAP[draft.mode].tradeMode === 'consign' ? '寄售：价格必须大于 0，且不超过同类近 30 天均价的 3 倍。' : '换物：价格仅作参考，可不填 0。' }}</small>
          </div>

          <div class="field-row">
            <div class="field">
              <label :for="`itemPrice-${index}`">参考转让价（元） <span>*</span></label>
              <div class="price-input"><span>¥</span><input :id="`itemPrice-${index}`" v-model.number="draft.price" type="number" min="0" step="1" placeholder="请输入价格" /></div>
              <small>价格用于展示和报价参考，平台不收款</small>
            </div>
            <div class="field">
              <label :for="`condition-${index}`">物品品相</label>
              <select :id="`condition-${index}`" v-model="draft.condition">
                <option>全新未拆</option><option>九成新</option><option>八成新</option><option>七成新</option><option>状态良好</option>
              </select>
            </div>
          </div>

          <div class="field">
            <label :for="`description-${index}`">物品描述 <span>*</span></label>
            <textarea :id="`description-${index}`" v-model="draft.description" rows="4" maxlength="1000" placeholder="说明使用情况、配件、瑕疵和实际成色，方便同学判断。" />
            <small>请如实描述外观和功能，至少 10 个字</small>
          </div>
          <div class="field">
            <label :for="`wish-${index}`">希望交换什么？</label>
            <input :id="`wish-${index}`" v-model="draft.wish" placeholder="例如：想换 Kindle，也接受补差价" />
          </div>

          <div class="field">
            <label>物品实拍图 <span>*</span> <small class="photo-count">{{ draft.files.length }} / 5</small></label>
            <div class="publish-photo-grid">
              <div v-for="(photo, photoIndex) in draft.images" :key="photoIndex" class="uploaded-photo">
                <img :src="photo" :alt="`第 ${index + 1} 件物品，第 ${photoIndex + 1} 张图片`" />
                <button type="button" :aria-label="`移除第 ${photoIndex + 1} 张图片`" @click="removePhoto(index, photoIndex)">×</button>
              </div>
              <label v-if="draft.images.length < 5" class="add-photo-tile">
                <UploadCloud :size="24" />
                <strong>上传图片</strong>
                <input type="file" multiple accept="image/png,image/jpeg,image/webp" :aria-label="`为第 ${index + 1} 件物品上传图片`" @change="onUpload($event, index)" />
              </label>
            </div>
            <small>每件上传 1～5 张 · JPG / PNG / WebP · 单张不超过 2 MB</small>
          </div>
        </section>

        <button v-if="batchMode && drafts.length < 10" class="add-more-draft" type="button" @click="addDraft"><Plus :size="17" /> 添加下一件物品</button>

        <section id="shared-handoff" class="form-card">
          <div class="form-section-title">
            <div><h2>共用交接信息</h2><p>{{ batchMode ? '本批次物品共用以下信息；实际时间地点可在私信中进一步确认。' : '公开校区即可，具体交接细节可以后续协商。' }}</p></div>
          </div>
          <div v-if="error && errorIndex === -1" class="form-error" role="alert"><Info :size="17" /> {{ error }}</div>
          <div class="field-row">
            <div class="field"><label for="sharedCampus">所在校区 <span>*</span></label><select id="sharedCampus" v-model="campus"><option v-for="place in campuses.filter(x => x !== '全部校区')" :key="place">{{ place }}</option></select></div>
            <div class="field"><label for="sharedPoint">建议交接地点</label><input id="sharedPoint" v-model="handoffPoint" maxlength="50" placeholder="例如：新校区图书馆一楼入口（可稍后再约）" /></div>
          </div>
          <div class="field-row">
            <div class="field"><label for="pickupFrom">最早可交接</label><input id="pickupFrom" v-model="pickupFrom" type="datetime-local" /></div>
            <div class="field"><label for="pickupUntil">最晚可交接</label><input id="pickupUntil" v-model="pickupUntil" type="datetime-local" /></div>
          </div>
          <small>优先选择校内公共场所，避免填写宿舍门牌和私人地址；批量发布时本批共用上述时段。</small>
        </section>

        <div class="publish-total-bar"><span>本次准备发布 <strong>{{ visibleDrafts.length }}</strong> 件物品 · 共 {{ previewImageCount }} 张图</span><strong>参考总价 ¥{{ previewTotal.toLocaleString('zh-CN') }}</strong></div>
        <div class="form-submit-actions">
          <button class="btn-outline-blue" type="button" @click="emit('back')">返回广场</button>
          <button class="btn-blue" type="submit" :disabled="submitting">
            <Loader2 v-if="submitting" :size="18" /> <Plus v-else :size="18" />
            {{ submitting ? '提交中…' : `确认发布 ${visibleDrafts.length} 件` }}
          </button>
        </div>
      </form>

      <aside class="publish-aside">
        <div class="preview-sticky">
          <div class="preview-header"><strong>实时预览</strong><span>商品展示效果</span></div>
          <div class="preview-product">
            <div class="preview-image" :style="{ background: firstDraft.images.length ? 'transparent' : '#eef4fc' }">
              <img v-if="firstDraft.images.length" :src="firstDraft.images[0]" alt="第一件物品预览" />
              <span v-else><ImagePlus :size="36" /><small>添加实拍图后显示</small></span>
            </div>
            <div class="preview-product-body">
              <span class="preview-tag">{{ firstDraft.listingKind === 'wanted' ? '加急收' : '出物' }} · {{ firstDraft.mode }}</span>
              <h3>{{ firstDraft.title || '你的物品标题将显示在这里' }}</h3>
              <small><MapPin :size="13" /> {{ campus }} · {{ firstDraft.condition }}</small>
              <strong class="product-price"><span class="yen">¥</span>{{ firstDraft.price ?? '—' }}</strong>
            </div>
          </div>
          <div class="publish-preview-summary">
            <div class="preview-summary-head"><strong>发布清单</strong><span>{{ visibleDrafts.length }} 件</span></div>
            <div v-for="(draft, index) in visibleDrafts" :key="index" class="preview-summary-item">
              <span>{{ index + 1 }}.</span>
              <strong>{{ draft.title || '待填写标题' }}</strong>
              <small>{{ draft.files.length }} 图</small>
              <b>¥{{ draft.price ?? '—' }}</b>
            </div>
            <p>校区：{{ campus }}<span v-if="handoffPoint"> · {{ handoffPoint }}</span></p>
            <p v-if="batchMode && batchKey">批次号：{{ batchKey.slice(0, 8) }}…（重试不会重复落库）</p>
          </div>
          <div class="preview-tips"><h3><Info :size="18" /> 发布提示</h3><p>每件照片和价格独立，批量发布时仅共享校区、地点与交接时段。</p><p>照片按行顺序逐件提交，第 2 件不会挂上第 1 件的图。</p></div>
        </div>
      </aside>
    </div>
  </div>
</template>
