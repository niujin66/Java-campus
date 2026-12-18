<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  AlertCircle, ArrowLeft, ArrowLeftRight, Boxes, CalendarClock, Check, ChevronRight,
  HandHeart, Info, Loader2, Package, Send, ShieldCheck, Sparkles,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  createOrder,
  SETTLEMENT_LABELS,
  type OrderSettlement,
  type OrderSummary,
  type OrderTradeMode,
} from '../api/order'

const props = defineProps<{
  itemId?: string | number
  itemTitle?: string
  itemPrice?: number | null
  itemCampus?: string
  itemSeller?: string
  /** 本人名下在售物品（交换模式选换取物用）；为空时降级为手工填写物品 ID */
  offerItems?: Array<{ itemId: number; title: string; price?: number | null }>
}>()

const emit = defineEmits<{
  back: []
  created: [orderId: number]
  toast: [text: string]
}>()

type ModeKey = 'exchange' | 'skill'

const route = useRoute()

const mode = ref<ModeKey>('exchange')
const offerItemId = ref('')
const message = ref('')
const serviceTerms = ref('')
const serviceDue = ref('')
const serviceDelivery = ref('')
const submitting = ref(false)
const errorText = ref('')
const errorHint = ref('')
const successText = ref('')

/**
 * 幂等键：进入页面时生成一次并保持，提交失败重试复用同一个 key，
 * 只有提交成功之后才允许换新 key（后端按 fromUserId+requestKey 幂等）。
 */
const requestKey = ref(createRequestKey())

const routeItemId = computed(() => String(route.params.itemId ?? ''))
const targetItemId = computed(() => String(props.itemId ?? routeItemId.value ?? ''))
const targetTitle = computed(() => props.itemTitle || `物品 #${targetItemId.value || '—'}`)
const offerItemList = computed(() => props.offerItems ?? [])

const tradeMode = computed<OrderTradeMode>(() => (mode.value === 'exchange' ? 'exchange' : 'consign'))
const settlement = computed<OrderSettlement>(() => (mode.value === 'exchange' ? 'goods' : 'skill'))
const settlementText = computed(() => SETTLEMENT_LABELS[settlement.value])
const modeSummary = computed(() =>
  mode.value === 'exchange'
    ? '交换模式 · 以物换物，需要选择一件本人名下的在售物品作为换取物'
    : '互助模式 · 技能换物，需要说明你能为对方提供的技能服务',
)
const messageLeft = computed(() => 200 - message.value.length)

onMounted(() => {
  // 进入页面即固化一次幂等键，后续重试不换 key。
  if (!requestKey.value) requestKey.value = createRequestKey()
})

function createRequestKey(): string {
  const uuid = globalThis.crypto?.randomUUID?.()
  if (uuid) return uuid
  // 兜底：不支持 randomUUID 的环境（旧浏览器 / 非安全上下文）也要能提交。
  const stamp = Date.now().toString(36)
  const random = Math.random().toString(36).slice(2, 10)
  return `req-${stamp}-${random}`
}

function switchMode(next: ModeKey) {
  if (mode.value === next) return
  mode.value = next
  errorText.value = ''
  errorHint.value = ''
  successText.value = ''
}

function toLocalDateTimeInput(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** <input type="datetime-local"> 的值转契约要求的 yyyy-MM-dd HH:mm:ss */
function normalizeServiceDue(value: string): string | undefined {
  const trimmed = value.trim()
  if (!trimmed) return undefined
  const normalized = trimmed.replace('T', ' ')
  return normalized.length === 16 ? `${normalized}:00` : normalized
}

function parseItemId(value: string): number | null {
  const trimmed = value.trim()
  if (!/^\d+$/.test(trimmed)) return null
  const parsed = Number(trimmed)
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null
}

function fail(text: string, hint = '') {
  errorText.value = text
  errorHint.value = hint
}

function describeError(error: unknown): { text: string; hint: string } {
  if (error instanceof ApiError) {
    if (error.code === 1003) {
      return { text: error.message || '当前身份无权发起这件流转', hint: '需使用已通过校园认证的学生账号，且换取物必须登记在本人名下。' }
    }
    if (error.code === 2004) {
      return { text: error.message || '目标物品当前不可流转', hint: '物品可能已下架、已被其他流转单占用，或换取物不在售，请刷新后重试。' }
    }
    if (error.code === 2016) {
      return { text: error.message || '该加急需求已过期', hint: '加急收帖已超过有效期，请在大厅选择仍在有效期内的需求。' }
    }
    if (error.code === 1002 || error.code === 1005) {
      return { text: error.message || '登录状态已失效', hint: '请重新登录后再发起流转。' }
    }
    if (error.code === 2005 || error.code === 2012) {
      return { text: error.message || '当前状态不允许该操作', hint: '请刷新页面查看流转单最新状态。' }
    }
    return { text: error.message || '发起流转失败，请稍后重试', hint: '' }
  }
  return { text: error instanceof Error ? error.message : '网络或系统繁忙，请稍后重试', hint: '' }
}

function buildInput() {
  const itemId = parseItemId(targetItemId.value)
  if (itemId === null) {
    fail('未能识别目标物品，请从物品详情页重新进入发起流转。')
    return null
  }
  if (mode.value === 'exchange') {
    const parsedOffer = parseItemId(offerItemId.value)
    if (parsedOffer === null) {
      fail('请选择一件本人名下的在售物品作为换取物。', '交换模式必须提供 offerItemId，否则后端会以 1003/2004 拒绝。')
      return null
    }
    if (parsedOffer === itemId) {
      fail('换取物不能与目标物品是同一件。')
      return null
    }
    return {
      itemId,
      tradeMode: 'exchange' as OrderTradeMode,
      settlement: 'goods' as OrderSettlement,
      offerItemId: parsedOffer,
      message: message.value.trim() || undefined,
      requestKey: requestKey.value,
    }
  }

  const terms = serviceTerms.value.trim()
  if (terms.length < 5) {
    fail('请把技能服务内容写清楚一些（至少 5 个字）。', 'settlement=skill 时 serviceTerms 为必填项。')
    return null
  }
  if (terms.length > 500) {
    fail('技能服务说明不能超过 500 字。')
    return null
  }
  const delivery = serviceDelivery.value.trim()
  if (delivery.length > 100) {
    fail('交付方式说明不能超过 100 字。')
    return null
  }
  return {
    itemId,
    tradeMode: 'consign' as OrderTradeMode,
    settlement: 'skill' as OrderSettlement,
    serviceTerms: terms,
    serviceDue: normalizeServiceDue(serviceDue.value),
    serviceDelivery: delivery || undefined,
    message: message.value.trim() || undefined,
    requestKey: requestKey.value,
  }
}

async function submit() {
  if (submitting.value) return
  errorText.value = ''
  errorHint.value = ''
  successText.value = ''
  const input = buildInput()
  if (!input) return

  submitting.value = true
  try {
    const summary: OrderSummary = await createOrder(input)
    // 提交成功：此刻才允许换新的幂等键。
    requestKey.value = createRequestKey()
    successText.value = `流转单已创建：${summary.orderNo || `#${summary.orderId}`}`
    emit('toast', successText.value)
    emit('created', summary.orderId)
  } catch (error) {
    const described = describeError(error)
    fail(described.text, described.hint)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回上一页</button>
      <ChevronRight :size="14" />
      <span>发起流转</span>
      <ChevronRight :size="14" />
      <span class="current">{{ targetTitle }}</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">START A LOOP</span>
        <h1>发起一次校园流转。</h1>
        <p>选择交换或技能互助，写清楚条件，对方确认后即可约定校内面交。</p>
      </div>
      <span class="publish-status"><ShieldCheck :size="16" /> 全程留痕 · 平台不收款</span>
    </div>

    <div class="order-form-grid">
      <form class="form-card order-form-card" novalidate @submit.prevent="submit">
        <div class="form-section-title">
          <span class="form-number">1</span>
          <div><h2>选择流转模式</h2><p>{{ modeSummary }}</p></div>
        </div>

        <div class="order-mode-switch" role="group" aria-label="流转模式">
          <button type="button" :class="{ active: mode === 'exchange' }" :aria-pressed="mode === 'exchange'" @click="switchMode('exchange')">
            <ArrowLeftRight :size="19" />
            <strong>交换模式</strong>
            <small>tradeMode=exchange · settlement=goods</small>
            <Check v-if="mode === 'exchange'" :size="15" class="order-mode-check" />
          </button>
          <button type="button" :class="{ active: mode === 'skill' }" :aria-pressed="mode === 'skill'" @click="switchMode('skill')">
            <HandHeart :size="19" />
            <strong>互助（技能）模式</strong>
            <small>tradeMode=consign · settlement=skill</small>
            <Check v-if="mode === 'skill'" :size="15" class="order-mode-check" />
          </button>
        </div>

        <div class="order-target-card">
          <span class="order-target-icon"><Package :size="22" /></span>
          <span>
            <small>目标物品 · itemId {{ targetItemId || '—' }}</small>
            <strong>{{ targetTitle }}</strong>
            <em v-if="itemCampus || itemSeller">{{ itemCampus || '校内' }}<template v-if="itemSeller"> · {{ itemSeller }}</template></em>
          </span>
          <b v-if="itemPrice !== null && itemPrice !== undefined">¥{{ itemPrice }}</b>
        </div>

        <template v-if="mode === 'exchange'">
          <div class="field">
            <label for="offerItemId">换取物 · 本人名下在售物品 <span>*</span></label>
            <select v-if="offerItemList.length" id="offerItemId" v-model="offerItemId">
              <option value="" disabled>选择一件你要换出的闲置</option>
              <option v-for="offer in offerItemList" :key="offer.itemId" :value="String(offer.itemId)">
                {{ offer.title }}（itemId {{ offer.itemId }}<template v-if="offer.price !== null && offer.price !== undefined"> · ¥{{ offer.price }}</template>）
              </option>
            </select>
            <input
              v-else
              id="offerItemId"
              v-model="offerItemId"
              inputmode="numeric"
              autocomplete="off"
              placeholder="填写本人名下在售物品的 itemId"
            />
            <small>交换模式必须提供 offerItemId，物品需为本人所有且状态在售；技能互助模式不会占用换取物。</small>
          </div>
        </template>

        <template v-else>
          <div class="field">
            <label for="serviceTerms">技能服务内容 <span>*</span></label>
            <textarea
              id="serviceTerms"
              v-model="serviceTerms"
              rows="4"
              maxlength="500"
              placeholder="例如：我可以帮你梳理高等数学（上）的重点题型，每周两次、每次一小时，在图书馆研讨间进行。"
            />
            <small>说明你能提供的具体技能、频次与达成标准（{{ serviceTerms.length }}/500）</small>
          </div>
          <div class="field-row">
            <div class="field">
              <label for="serviceDue">期望交付截止时间</label>
              <input id="serviceDue" v-model="serviceDue" type="datetime-local" :min="toLocalDateTimeInput(new Date())" />
              <small>可选 · 提交时按 yyyy-MM-dd HH:mm:ss 传给后端</small>
            </div>
            <div class="field">
              <label for="serviceDelivery">交付方式</label>
              <input id="serviceDelivery" v-model="serviceDelivery" maxlength="100" placeholder="例如：线下陪练 + 课后答疑" />
              <small>可选 · 不超过 100 字</small>
            </div>
          </div>
        </template>

        <div class="field">
          <label for="orderMessage">给对方留言</label>
          <textarea id="orderMessage" v-model="message" rows="3" maxlength="200" placeholder="打个招呼，说明你希望的交接时间、地点或特别说明。" />
          <small>可选 · {{ messageLeft }} / 200</small>
        </div>

        <div class="order-key-note">
          <Info :size="16" />
          <span>本次提交的幂等键已生成并保持不变；提交失败后重试会复用同一 requestKey，不会重复建单。</span>
        </div>

        <div v-if="errorText" class="form-error" role="alert">
          <AlertCircle :size="17" />
          <span>{{ errorText }}<em v-if="errorHint">{{ errorHint }}</em></span>
        </div>
        <div v-if="successText" class="order-success" role="status">
          <Check :size="17" /> {{ successText }}
        </div>

        <div class="form-submit-actions">
          <button class="btn-outline-blue" type="button" :disabled="submitting" @click="emit('back')">返回</button>
          <button class="btn-blue" type="submit" :disabled="submitting">
            <Loader2 v-if="submitting" :size="17" class="order-spin" />
            <Send v-else :size="17" />
            {{ submitting ? '提交中…' : '确认发起流转' }}
          </button>
        </div>
      </form>

      <aside class="order-aside">
        <div class="preview-sticky">
          <div class="preview-header"><strong><Sparkles :size="16" /> 流转摘要</strong><span>提交前确认</span></div>
          <div class="order-summary-card">
            <div><small>流转模式</small><strong>{{ tradeMode === 'exchange' ? '交换模式' : '互助（技能）模式' }}</strong></div>
            <div><small>tradeMode</small><strong>{{ tradeMode }}</strong></div>
            <div><small>settlement</small><strong>{{ settlement }} · {{ settlementText }}</strong></div>
            <div><small>目标物品</small><strong>{{ targetTitle }}</strong></div>
            <div v-if="mode === 'exchange'"><small>换取物 itemId</small><strong>{{ offerItemId || '未选择' }}</strong></div>
            <div v-else><small>技能服务</small><strong>{{ serviceTerms ? `${serviceTerms.length} 字` : '未填写' }}</strong></div>
            <div><small>留言</small><strong>{{ message ? `${message.length} / 200` : '无' }}</strong></div>
          </div>
          <div class="preview-tips">
            <h3><Boxes :size="18" /> 流转提示</h3>
            <p><CalendarClock :size="14" /> 对方确认后，可在流转单详情继续预约面交。</p>
            <p><ShieldCheck :size="14" /> 请在图书馆等校内公共场所当面交接并核验物品。</p>
            <p><Info :size="14" /> 平台不代收款项，请勿提前转账。</p>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>
