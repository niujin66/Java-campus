<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { ArrowLeft, Check, ChevronRight, ImagePlus, Info, MapPin, Plus, Trash2, UploadCloud } from 'lucide-vue-next'
import { campuses, type Listing, type ListingMode } from '../data/items'
import { checkPublication, getPublicationPolicy, type Category, type PublicationPolicy } from '../api/creditModeration'
import { buildPublishListings, validateDraft, validateImageSelection, type PublishDraft } from '../lib/publishing'

const emit = defineEmits<{ back: []; published: [items: Listing[]] }>()

const modes: ListingMode[] = ['换物优先', '低价转让', '支持换物', '技能换物']
const batchMode = ref(false)
const campus = ref('新校区')
const handoffPoint = ref('')
const availableTime = ref('课余时间 09:00–21:00')
const error = ref('')
const errorIndex = ref<number | null>(null)
const policy = ref<PublicationPolicy>()
const checkingPolicy = ref(false)
const policyError = ref('')
const categories = computed(() => policy.value?.categories ?? [])
const topCategories = computed(() => categories.value.filter(category => !category.parentId))
const categoryIndex = computed(() => new Map(categories.value.map(category => [category.id, category])))

type CategorizedDraft = PublishDraft & { categoryId: number | ''; subcategoryId: number | '' }

function makeDraft(): CategorizedDraft {
  return {
    categoryId: '', subcategoryId: '',
    title: '', category: '', subcategory: '', price: null,
    description: '', images: [], condition: '九成新',
    mode: '换物优先', wish: '',
  }
}

function subcategories(parent: number | ''): Category[] {
  if (!parent) return []
  return categories.value.filter(category => {
    let ancestor = category.parentId
    while (ancestor) {
      if (ancestor === parent) return true
      ancestor = categoryIndex.value.get(ancestor)?.parentId ?? null
    }
    return false
  })
}

async function refreshPolicy() {
  checkingPolicy.value = true
  policyError.value = ''
  try {
    policy.value = await getPublicationPolicy()
  } catch (failure) {
    policy.value = undefined
    policyError.value = (failure as Error).message
  } finally {
    checkingPolicy.value = false
  }
}

onMounted(refreshPolicy)

const drafts = ref<CategorizedDraft[]>([makeDraft()])
const visibleDrafts = computed(() => batchMode.value ? drafts.value : drafts.value.slice(0, 1))
const firstDraft = computed(() => drafts.value[0])
const previewTotal = computed(() => visibleDrafts.value.reduce((sum, item) => sum + (Number(item.price) || 0), 0))

function switchMode(next: boolean) {
  if (next && drafts.value.length === 1) drafts.value.push(makeDraft())
  batchMode.value = next
  clearError()
}

function addDraft() {
  if (drafts.value.length >= 10) return
  drafts.value.push(makeDraft())
}

function removeDraft(index: number) {
  if (index < 1) return
  drafts.value.splice(index, 1)
  clearError()
}

function clearError() {
  error.value = ''
  errorIndex.value = null
}

function showError(message: string, index: number) {
  error.value = message
  errorIndex.value = index
  nextTick(() => document.getElementById(index >= 0 ? `publish-item-${index}` : 'shared-handoff')?.scrollIntoView({ behavior: 'smooth', block: 'center' }))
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
    draft.images.push(...photos)
    clearError()
  } catch {
    showError('图片读取失败，请重新选择', index)
  }
}

async function submit() {
  if (checkingPolicy.value) return
  clearError()
  await refreshPolicy()
  if (!policy.value?.canPublish) return
  const selectedIds: number[] = []
  for (const [index, draft] of visibleDrafts.value.entries()) {
    const root = draft.categoryId ? categoryIndex.value.get(draft.categoryId) : undefined
    const options = subcategories(draft.categoryId)
    const child = options.find(category => category.id === draft.subcategoryId)
    draft.category = root && !root.parentId ? root.name : ''
    draft.subcategory = child?.name ?? (options.length ? '' : draft.category)
    const issue = validateDraft(draft)
    if (issue) return showError(`第 ${index + 1} 件物品：${issue}`, index)
    if (root) selectedIds.push(child?.id ?? root.id)
  }
  if (!campus.value) return showError('请选择所在校区', -1)

  const items = buildPublishListings(
    visibleDrafts.value,
    { campus: campus.value, point: handoffPoint.value, time: availableTime.value },
    Date.now(),
    batchMode.value,
  )
  checkingPolicy.value = true
  try {
    await checkPublication(selectedIds)
  } catch (failure) {
    return showError((failure as Error).message, -1)
  } finally {
    checkingPolicy.value = false
  }
  emit('published', items)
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
      <span class="publish-status"><Check :size="16" /> 本地交互演示 · 暂不保存到服务器</span>
    </div>

    <div class="publish-mode-switch" role="group" aria-label="发布模式">
      <button type="button" :class="{ active: !batchMode }" :aria-pressed="!batchMode" @click="switchMode(false)">单件发布</button>
      <button type="button" :class="{ active: batchMode }" :aria-pressed="batchMode" @click="switchMode(true)">批量发布</button>
      <span>毕业清宿舍？使用批量模式，一次发布多件物品，共用交接信息。</span>
    </div>

    <div class="publish-grid">
      <form class="publish-form" @submit.prevent="submit">
        <p v-if="checkingPolicy" role="status">正在核对发布资格和分类…</p>
        <div v-if="policyError" class="form-error" role="alert">
          {{ policyError }} <button class="btn-outline-blue" type="button" @click="refreshPolicy">重试</button>
        </div>
        <p v-else-if="policy && !policy.canPublish" class="form-error" role="alert">
          {{ policy.restrictedByAdmin ? '管理员已限制此账号发布。' : `当前积分 ${policy.creditScore} 分，达到 60 分后可发布。` }}
        </p>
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
            <input :id="`itemTitle-${index}`" v-model="draft.title" maxlength="50" autocomplete="off" placeholder="例如：iPad Air 5 64G 星光色 · 九成新" />
            <small>这是广场商品卡片上的标题，尽量写明品牌、型号和特点（{{ draft.title.length }}/50）</small>
          </div>

          <div class="field-row">
            <div class="field">
              <label :for="`category-${index}`">物品分类 <span>*</span></label>
              <select :id="`category-${index}`" v-model="draft.categoryId" @change="draft.subcategoryId = ''">
                <option value="" disabled>选择物品大类</option>
                <option v-for="cat in topCategories" :key="cat.id" :value="cat.id">{{ cat.name }}</option>
              </select>
            </div>
            <div class="field">
              <label :for="`subcategory-${index}`">细分类目 <span>*</span></label>
              <select :id="`subcategory-${index}`" v-model="draft.subcategoryId" :disabled="!subcategories(draft.categoryId).length">
                <option value="" disabled>选择细分类目</option>
                <option v-for="sub in subcategories(draft.categoryId)" :key="sub.id" :value="sub.id">{{ sub.name }}</option>
              </select>
            </div>
          </div>

          <div class="field">
            <label>流转方式 <span>*</span></label>
            <div class="mode-select-grid">
              <button v-for="value in modes" :key="value" type="button" :class="{ selected: draft.mode === value }" @click="draft.mode = value">
                <strong>{{ value }}</strong><Check v-if="draft.mode === value" :size="15" />
              </button>
            </div>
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
            <label>物品实拍图 <span>*</span> <small class="photo-count">{{ draft.images.length }} / 5</small></label>
            <div class="publish-photo-grid">
              <div v-for="(photo, photoIndex) in draft.images" :key="photoIndex" class="uploaded-photo">
                <img :src="photo" :alt="`第 ${index + 1} 件物品，第 ${photoIndex + 1} 张图片`" />
                <button type="button" :aria-label="`移除第 ${photoIndex + 1} 张图片`" @click="draft.images.splice(photoIndex, 1)">×</button>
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
            <div class="field"><label for="sharedTime">建议交接时段</label><select id="sharedTime" v-model="availableTime"><option>课余时间 09:00–21:00</option><option>工作日 12:00–14:00</option><option>工作日 18:00–21:00</option><option>周末 09:00–21:00</option></select></div>
          </div>
          <div class="field">
            <label for="sharedPoint">建议交接地点</label>
            <input id="sharedPoint" v-model="handoffPoint" maxlength="60" placeholder="例如：新校区图书馆一楼入口（可稍后再约）" />
            <small>优先选择校内公共场所，避免填写宿舍门牌和私人地址。</small>
          </div>
        </section>

        <div class="publish-total-bar"><span>本次准备发布 <strong>{{ visibleDrafts.length }}</strong> 件物品</span><strong>参考总价 ¥{{ previewTotal.toLocaleString('zh-CN') }}</strong></div>
        <div class="form-submit-actions"><button class="btn-outline-blue" type="button" @click="emit('back')">返回广场</button><button class="btn-blue" type="submit" :disabled="checkingPolicy || !policy?.canPublish"><Plus :size="18" /> 确认发布 {{ visibleDrafts.length }} 件</button></div>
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
              <span class="preview-tag">{{ firstDraft.mode }}</span>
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
              <small>{{ draft.images.length }} 图</small>
              <b>¥{{ draft.price ?? '—' }}</b>
            </div>
            <p>校区：{{ campus }}<span v-if="handoffPoint"> · {{ handoffPoint }}</span></p>
          </div>
          <div class="preview-tips"><h3><Info :size="18" /> 发布提示</h3><p>每件照片和价格独立，批量发布时仅共享校区及交接建议。</p><p>这是前端演示，发布内容仅在当前页面会话内保留。</p></div>
        </div>
      </aside>
    </div>
  </div>
</template>
