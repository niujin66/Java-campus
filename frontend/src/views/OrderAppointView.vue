<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertCircle, ArrowLeft, CalendarClock, Check, ChevronRight, Clock3, Copy, HandHeart,
  Info, KeyRound, Loader2, MapPin, QrCode, RefreshCw, ScanLine, ShieldCheck, Sparkles,
  UserRound, XCircle,
} from 'lucide-vue-next'
import { fetchOrderDetail, orderStatusLabel, settlementLabel, type OrderDetail } from '../api/order'
import { fetchOrderQrCode, submitAppoint, submitVerify, type OrderQrCode } from '../api/appoint'
import {
  APPOINT_PLACES, APPOINT_VERSION_INVALID_HINT, SKILL_NOT_READY_HINT,
  appointVersionLabel, buildSlotGrid, canAppoint, canVerify, describeAppointError,
  describeVerifyOutcome, extractVerifyCode, formatAppointTime, isSkillBlocked, validateAppoint,
  type AppointSlot,
} from '../lib/appoint'

const props = defineProps<{ orderId?: string | number }>()

const emit = defineEmits<{
  back: []
  toast: [text: string]
}>()

const route = useRoute()
const router = useRouter()

const order = ref<OrderDetail | null>(null)
const loading = ref(false)
const loadError = ref('')
const loadErrorHint = ref('')

const selectedDate = ref(toDateInput(new Date()))
const selectedSlot = ref('')
const selectedPlace = ref(APPOINT_PLACES[0] ?? '')
const submitting = ref(false)
const formError = ref('')
const formErrorHint = ref('')
const formNotice = ref('')

const qr = ref<OrderQrCode | null>(null)
const qrLoading = ref(false)
const qrError = ref('')
const qrErrorHint = ref('')
const copyState = ref('')

const verifyInput = ref('')
const verifying = ref(false)
const verifyError = ref('')
const verifyErrorHint = ref('')
const verifyOutcome = ref<{ tone: 'success' | 'repeat'; text: string } | null>(null)

const today = toDateInput(new Date())
const routeOrderId = computed(() => String(route.params.id ?? ''))
const activeOrderId = computed(() => String(props.orderId ?? routeOrderId.value ?? ''))
/** 模板里统一用非空视图对象，避免在嵌套分支里反复判空。 */
const orderView = computed<OrderDetail | null>(() => order.value)

const statusText = computed(() => orderStatusLabel(order.value?.orderStatus))
const settlementText = computed(() => settlementLabel(order.value?.settlement))
/** 角色只用后端返回的 actorRole，禁止前端比较 userId */
const roleText = computed(() => {
  switch (order.value?.actorRole) {
    case 'from': return '我是发起方'
    case 'to': return '我是物品所有者'
    case 'provider': return '我是技能交付方'
    case 'admin': return '管理员视角'
    default: return '角色未知'
  }
})

const isFinished = computed(() => order.value?.orderStatus === 3)
const isClosed = computed(() => order.value?.orderStatus === 4 || order.value?.orderStatus === 5)
const skillBlocked = computed(() => isSkillBlocked(order.value))
const appointable = computed(() => canAppoint(order.value))
const verifiable = computed(() => canVerify(order.value))
const isRebook = computed(() => (order.value?.appointVersion ?? 0) > 0)
const submitLabel = computed(() => (isRebook.value ? '提交改约' : '确认预约'))

const versionText = computed(() => appointVersionLabel(order.value?.appointVersion))
const appointTimeText = computed(() => formatAppointTime(order.value?.appointTime))
const appointPlaceText = computed(() => (order.value?.appointPlace ?? '').trim() || '尚未预约')
const finishTimeText = computed(() => (order.value?.finishTime ? formatAppointTime(order.value.finishTime) : '以对方核销时间为准'))

const slots = computed<AppointSlot[]>(() => buildSlotGrid(selectedDate.value, new Date()))
const slotHint = computed(() => {
  if (!slots.value.length) return '请先选择面交日期'
  const picked = slots.value.find(slot => slot.value === selectedSlot.value)
  if (picked) return `已选择 ${selectedDate.value} ${picked.label}`
  return '灰色档位表示已过期或已被占用，请选择其他时段'
})

const qrExpiryText = computed(() => {
  const raw = qr.value?.expiresAt
  if (!raw) return '有效期至预约后 24 小时内（以预约时间为准）'
  return `有效期至 ${formatAppointTime(raw)}（预约后 24 小时内需完成核销）`
})
const qrRemainingText = computed(() => {
  const raw = qr.value?.expiresAt
  if (!raw) return ''
  const target = new Date(raw.replace(' ', 'T'))
  if (Number.isNaN(target.getTime())) return ''
  const diffMinutes = Math.floor((target.getTime() - Date.now()) / 60000)
  if (diffMinutes <= 0) return '该版本核销码已过期，请刷新或重新预约'
  const hours = Math.floor(diffMinutes / 60)
  const minutes = diffMinutes % 60
  return hours > 0 ? `剩余约 ${hours} 小时 ${minutes} 分钟` : `剩余约 ${minutes} 分钟`
})
const qrBlockedHint = computed(() => {
  if (isFinished.value) return '本单已完成核销，无需再出示二维码。'
  if (isClosed.value) return `本单已${statusText.value}，核销码不再可用。`
  if (skillBlocked.value) return SKILL_NOT_READY_HINT
  return '订单进入待面交（orderStatus=2）后即可出示核销码，请先完成预约。'
})

function toDateInput(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function applyOrder(next: OrderDetail, notice = '') {
  order.value = next
  formError.value = ''
  formErrorHint.value = ''
  formNotice.value = notice
}

/** 改约场景下把已有安排回填成表单初值，方便用户只改时间或地点 */
function prefillFromOrder(next: OrderDetail) {
  const place = (next.appointPlace ?? '').trim()
  if (place && APPOINT_PLACES.includes(place)) selectedPlace.value = place
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}):(\d{2})/.exec((next.appointTime ?? '').trim())
  if (!matched) return
  selectedDate.value = matched[1]
  const value = `${matched[1]} ${matched[2]}:${matched[3]}:00`
  const slot = buildSlotGrid(matched[1], new Date()).find(item => item.value === value)
  selectedSlot.value = slot && !slot.disabled ? value : ''
}

async function load() {
  const id = Number(activeOrderId.value)
  if (!Number.isSafeInteger(id) || id <= 0) {
    order.value = null
    loadError.value = '流转单编号无效，无法加载预约信息。'
    loadErrorHint.value = '请从「我的流转」或流转单详情重新进入本页。'
    return
  }
  if (loading.value) return
  loading.value = true
  loadError.value = ''
  loadErrorHint.value = ''
  try {
    const next = await fetchOrderDetail(id)
    applyOrder(next)
    prefillFromOrder(next)
    // 进入页面即尝试取当前版本的核销码；未到待面交态时不请求，避免无意义地撞 2005。
    if (canVerify(next)) await loadQrCode()
    else qr.value = null
  } catch (error) {
    order.value = null
    const described = describeAppointError(error)
    loadError.value = described.text
    loadErrorHint.value = described.hint
  } finally {
    loading.value = false
  }
}

async function loadQrCode() {
  const id = Number(activeOrderId.value)
  if (!Number.isSafeInteger(id) || id <= 0) return
  if (!canVerify(order.value) || qrLoading.value) return
  qrLoading.value = true
  qrError.value = ''
  qrErrorHint.value = ''
  try {
    qr.value = await fetchOrderQrCode(id)
    copyState.value = ''
  } catch (error) {
    // 取码失败（2005 尚未预约 / 2012 已结束 / 1003 非参与方）不显示空白二维码框。
    qr.value = null
    const described = describeAppointError(error)
    qrError.value = described.text
    qrErrorHint.value = described.hint
  } finally {
    qrLoading.value = false
  }
}

function selectSlot(slot: AppointSlot) {
  if (slot.disabled || !appointable.value || submitting.value) return
  selectedSlot.value = slot.value
}

/** 用户切换日期时清空已选时段（程序化回填日期不会触发 change，避免把改约初值清掉） */
function onDateChange() {
  selectedSlot.value = ''
}

async function onSubmitAppoint() {
  const current = order.value
  if (!current || submitting.value) return
  formError.value = ''
  formErrorHint.value = ''
  formNotice.value = ''
  const input = { appointTime: selectedSlot.value, appointPlace: selectedPlace.value.trim() }
  const invalid = validateAppoint(input)
  if (invalid) {
    formError.value = invalid
    return
  }

  submitting.value = true
  try {
    const next = await submitAppoint({
      orderId: current.orderId,
      appointTime: input.appointTime,
      appointPlace: input.appointPlace,
      // 乐观锁：必须传当前版本，改约冲突时后端返回 2017。
      expectedVersion: current.appointVersion ?? 0,
    })
    const notice = `${isRebook.value ? '改约' : '预约'}成功：${formatAppointTime(next.appointTime)} · ${next.appointPlace ?? input.appointPlace}（${appointVersionLabel(next.appointVersion)}）`
    applyOrder(next, notice)
    if (canVerify(next)) {
      qr.value = null
      await loadQrCode()
      emit('toast', '面交安排已更新，旧版本二维码已失效。')
    } else {
      emit('toast', '面交预约已提交。')
    }
    verifyOutcome.value = null
    verifyInput.value = ''
  } catch (error) {
    const described = describeAppointError(error)
    formError.value = described.text
    formErrorHint.value = described.hint
  } finally {
    submitting.value = false
  }
}

async function copyVerifyCode() {
  const code = qr.value?.verifyCode
  if (!code) return
  let done = false
  try {
    if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(code)
      done = true
    }
  } catch {
    done = false
  }
  copyState.value = done ? '核销码已复制到剪贴板' : '浏览器未授权剪贴板，请手动选中核销码复制'
  if (done) emit('toast', '核销码已复制')
}

async function onSubmitVerify() {
  if (verifying.value || !verifiable.value) return
  verifyError.value = ''
  verifyErrorHint.value = ''
  verifyOutcome.value = null
  // 兼容整段扫码载荷：先按 code= 提取令牌，纯 32 位码直接使用，其他原样交给后端判 2011。
  const code = extractVerifyCode(verifyInput.value)
  if (!code) {
    verifyError.value = '请粘贴或输入核销码后再确认核销。'
    return
  }

  verifying.value = true
  try {
    const result = await submitVerify(code)
    verifyOutcome.value = describeVerifyOutcome(result)
    verifyInput.value = ''
    qr.value = null
    emit('toast', result.alreadyVerified ? '该核销码此前已核销成功，本次不重复计分。' : '核销成功，流转单已完成。')
    // 刷新订单详情：orderStatus 变为 3，预约/核销区自动转为只读摘要。
    await load()
  } catch (error) {
    const described = describeAppointError(error)
    verifyError.value = described.text
    verifyErrorHint.value = described.hint
  } finally {
    verifying.value = false
  }
}

function goDetail() {
  void router.push({ name: 'order-detail', params: { id: activeOrderId.value } }).catch(() => undefined)
}

function goBack() {
  emit('back')
}

onMounted(() => { void load() })
watch(activeOrderId, () => { void load() })
</script>

<template>
  <div class="container-wide order-page appoint-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="goBack"><ArrowLeft :size="17" /> 返回流转单详情</button>
      <ChevronRight :size="14" />
      <span>预约面交与现场核销</span>
      <ChevronRight :size="14" />
      <span class="current">{{ order?.orderNo || `#${activeOrderId}` }}</span>
    </div>

    <div v-if="loading && !orderView" class="order-state" role="status">
      <Loader2 :size="28" class="order-spin" />
      <p>正在加载预约信息…</p>
    </div>

    <div v-else-if="loadError && !orderView" class="order-state" role="alert">
      <AlertCircle :size="30" />
      <h2>预约信息加载失败</h2>
      <p>{{ loadError }}</p>
      <p v-if="loadErrorHint">{{ loadErrorHint }}</p>
      <div class="order-state-actions">
        <button class="btn-outline-blue" type="button" @click="goBack">返回流转单详情</button>
        <button class="btn-blue" type="button" @click="load"><RefreshCw :size="16" /> 重新加载</button>
      </div>
    </div>

    <template v-else-if="orderView">
      <div class="publish-page-header appoint-head">
        <div>
          <span class="section-eyebrow">APPOINT &amp; VERIFY</span>
          <h1>预约面交与现场核销</h1>
          <p>约定校内公共自提点与时段，双方出示同一版本二维码后在现场完成核销。</p>
        </div>
        <span class="publish-status"><ShieldCheck :size="16" /> 核销码仅本单双方可见</span>
      </div>

      <section class="order-panel appoint-version-card">
        <h2><CalendarClock :size="18" /> 预约版本确认</h2>
        <dl class="order-facts">
          <div><dt>流转单号</dt><dd>{{ orderView.orderNo || `#${orderView.orderId}` }}</dd></div>
          <div><dt>当前预约版本 appointVersion</dt><dd><span class="appoint-version-badge">{{ versionText }}</span></dd></div>
          <div><dt>预约时间 appointTime</dt><dd>{{ appointTimeText }}</dd></div>
          <div><dt>面交地点 appointPlace</dt><dd>{{ appointPlaceText }}</dd></div>
          <div><dt>订单状态 orderStatus</dt><dd>{{ orderView.orderStatus }} · {{ statusText }}</dd></div>
          <div><dt>结算方式 settlement</dt><dd>{{ orderView.settlement }} · {{ settlementText }}</dd></div>
          <div><dt>我在本单的角色 actorRole</dt><dd><span class="order-role">{{ orderView.actorRole ?? '未知' }}</span> · {{ roleText }}</dd></div>
        </dl>
        <p class="order-panel-note"><Info :size="15" /> 角色与权限只用后端返回的 actorRole 判定，前端不比较 userId；核销码只由扫码取码接口回传，详情接口永不回传。</p>
      </section>

      <div v-if="isFinished" class="appoint-banner done" role="status">
        <Check :size="18" /> 本单已完成 · 完成时间 {{ finishTimeText }}，预约与核销流程已闭环，表单与核销入口转为只读。
      </div>
      <div v-else-if="isClosed" class="appoint-banner closed" role="alert">
        <XCircle :size="18" />
        <span>本单已{{ statusText }}<template v-if="orderView.closeReason"> · 关闭原因：{{ orderView.closeReason }}</template>，无法继续预约或核销。</span>
      </div>
      <div v-else-if="skillBlocked" class="appoint-guard" role="alert">
        <HandHeart :size="18" />
        <span>{{ SKILL_NOT_READY_HINT }}。</span>
        <button class="btn-outline-blue" type="button" @click="goDetail">前往 08 流转单详情完成服务交付确认</button>
      </div>
      <div v-else-if="!appointable" class="appoint-banner pending" role="status">
        <Clock3 :size="18" /> 订单当前为「{{ statusText }}」，对方确认接单（orderStatus=1）后即可预约面交。
      </div>

      <div class="appoint-layout">
        <section class="order-panel appoint-form">
          <h2><MapPin :size="18" /> {{ isRebook ? '修改面交安排' : '预约面交' }}</h2>
          <div v-if="skillBlocked" class="appoint-guard compact" role="alert">
            <HandHeart :size="16" />
            <span>{{ SKILL_NOT_READY_HINT }}。</span>
            <button class="btn-outline-blue" type="button" @click="goDetail">前往 08 完成服务交付确认</button>
          </div>

          <div class="field">
            <label for="appointDate">面交日期 <span>*</span></label>
            <input id="appointDate" v-model="selectedDate" type="date" :min="today" :disabled="!appointable || submitting" @change="onDateChange" />
            <small>可预约时段为 09:00–21:00，每 30 分钟一档</small>
          </div>

          <div class="field">
            <label>面交时段 <span>*</span></label>
            <div class="appoint-slot-grid" role="group" aria-label="面交时段">
              <button
                v-for="slot in slots"
                :key="slot.value"
                class="appoint-slot"
                type="button"
                :class="{ active: slot.value === selectedSlot, locked: slot.disabled }"
                :disabled="slot.disabled || !appointable || submitting"
                :aria-pressed="slot.value === selectedSlot"
                @click="selectSlot(slot)"
              >
                {{ slot.label }}
              </button>
            </div>
            <small class="appoint-slot-hint">{{ slotHint }}</small>
          </div>

          <div class="field">
            <label for="appointPlace">校内自提点 <span>*</span></label>
            <select id="appointPlace" v-model="selectedPlace" :disabled="!appointable || submitting">
              <option v-for="place in APPOINT_PLACES" :key="place" :value="place">{{ place }}</option>
            </select>
            <small>请选择人多、有监控的校内公共区域，便于当面核验物品与配件。</small>
          </div>

          <div v-if="formError" class="form-error" role="alert">
            <AlertCircle :size="17" />
            <span>{{ formError }}<em v-if="formErrorHint">{{ formErrorHint }}</em></span>
          </div>
          <div v-if="formNotice" class="order-success" role="status"><Check :size="17" /> {{ formNotice }}</div>

          <div class="form-submit-actions">
            <button class="btn-outline-blue" type="button" :disabled="loading || submitting" @click="load">
              <Loader2 v-if="loading" :size="16" class="order-spin" /><RefreshCw v-else :size="16" /> 刷新状态
            </button>
            <button class="btn-blue" type="button" :disabled="!appointable || submitting" @click="onSubmitAppoint">
              <Loader2 v-if="submitting" :size="17" class="order-spin" /><CalendarClock v-else :size="17" />
              {{ submitting ? '提交中…' : submitLabel }}
            </button>
          </div>
        </section>

        <section class="order-panel appoint-qr-panel">
          <h2><QrCode :size="18" /> 现场核销二维码</h2>
          <p class="order-panel-note"><Info :size="15" /> 二维码仅本单双方可见，请勿外传；改约成功后旧版本立即失效。</p>

          <div v-if="qrError" class="form-error" role="alert">
            <AlertCircle :size="17" />
            <span>{{ qrError }}<em v-if="qrErrorHint">{{ qrErrorHint }}</em></span>
          </div>

          <div v-if="qrLoading && !qr" class="appoint-qr-loading" role="status">
            <Loader2 :size="22" class="order-spin" />
            <span>正在获取当前版本核销码…</span>
          </div>

          <div v-else-if="qr" class="appoint-qr-frame">
            <div class="appoint-qr-image">
              <img :src="qr.qrImageUrl" :alt="`流转单 ${qr.orderId} 第 ${qr.appointVersion} 版现场核销二维码`" />
            </div>
            <div class="appoint-qr-meta">
              <span class="appoint-version-badge">{{ appointVersionLabel(qr.appointVersion) }}</span>
              <span class="appoint-qr-expiry"><Clock3 :size="14" /> {{ qrExpiryText }}</span>
              <span v-if="qrRemainingText" class="appoint-qr-remaining">{{ qrRemainingText }}</span>
            </div>
            <div class="appoint-code">
              <span>核销码</span>
              <code>{{ qr.verifyCode }}</code>
              <button class="btn-outline-blue" type="button" @click="copyVerifyCode"><Copy :size="15" /> 复制</button>
            </div>
            <p v-if="copyState" class="appoint-copy-state" role="status">{{ copyState }}</p>
            <button class="order-refresh" type="button" :disabled="qrLoading" @click="loadQrCode">
              <Loader2 v-if="qrLoading" :size="14" class="order-spin" /><RefreshCw v-else :size="14" /> 刷新二维码
            </button>
          </div>

          <div v-else-if="verifiable" class="appoint-qr-empty">
            <QrCode :size="26" />
            <p>核销码尚未加载，点击下方按钮获取当前版本的二维码。</p>
            <button class="btn-blue" type="button" :disabled="qrLoading" @click="loadQrCode">
              <Loader2 v-if="qrLoading" :size="17" class="order-spin" /><QrCode v-else :size="17" /> 显示核销二维码
            </button>
          </div>

          <div v-else class="appoint-qr-empty">
            <QrCode :size="26" />
            <p>{{ qrBlockedHint }}</p>
          </div>

          <p class="order-panel-note"><ShieldCheck :size="15" /> 请勿把二维码截图发到群里；核销码等同完成凭证，现场当面出示即可。</p>
        </section>
      </div>

      <div class="appoint-layout appoint-layout-secondary">
        <section class="order-panel appoint-verify-panel">
          <h2><ScanLine :size="18" /> 现场核销</h2>
          <p class="order-panel-note"><KeyRound :size="15" /> 双方到场后，粘贴对方出示的整段扫码结果或 32 位核销码即可完成核销。</p>

          <div v-if="skillBlocked" class="appoint-guard compact" role="alert">
            <HandHeart :size="16" />
            <span>{{ SKILL_NOT_READY_HINT }}。</span>
            <button class="btn-outline-blue" type="button" @click="goDetail">前往 08 完成服务交付确认</button>
          </div>

          <form class="appoint-verify-form" novalidate @submit.prevent="onSubmitVerify">
            <div class="field">
              <label for="verifyCode">核销码 <span>*</span></label>
              <input
                id="verifyCode"
                v-model="verifyInput"
                autocomplete="off"
                :disabled="!verifiable || verifying"
                placeholder="粘贴整段扫码结果，或 32 位核销码"
              />
              <small>支持 campus-loop://order/verify?... 整段载荷，提交前会自动提取其中的令牌。</small>
            </div>
            <div v-if="verifyError" class="form-error" role="alert">
              <AlertCircle :size="17" />
              <span>{{ verifyError }}<em v-if="verifyErrorHint">{{ verifyErrorHint }}</em></span>
            </div>
            <div v-if="verifyOutcome" class="order-success" :class="{ 'is-repeat': verifyOutcome.tone === 'repeat' }" role="status">
              <Check :size="17" /> {{ verifyOutcome.text }}
            </div>
            <button class="btn-blue appoint-verify-submit" type="submit" :disabled="!verifiable || verifying">
              <Loader2 v-if="verifying" :size="17" class="order-spin" /><ScanLine v-else :size="17" />
              {{ verifying ? '核销中…' : '确认核销' }}
            </button>
          </form>
          <p class="order-panel-note"><ShieldCheck :size="15" /> 核销成功后流转单进入已完成；重复扫码会回显首次核销时间，不重复计分。</p>
        </section>

        <section class="order-panel appoint-version-note">
          <h2><Sparkles :size="18" /> 预约版本失效说明</h2>
          <p class="appoint-note-text">{{ APPOINT_VERSION_INVALID_HINT }}。</p>
          <ul class="appoint-note-list">
            <li>每次改约 appointVersion 自增，只有最新版本的二维码可以核销。</li>
            <li>旧版本二维码核销会返回 2011，请让对方刷新页面重新出示。</li>
            <li>核销有效期 = 预约时间 + 24 小时，超时会关闭流转单。</li>
            <li>改约需回传当前 appointVersion，版本冲突返回 2017。</li>
          </ul>
          <p class="order-panel-note"><UserRound :size="15" /> 我在本单的角色：{{ roleText }}（actorRole={{ orderView.actorRole ?? '未知' }}）</p>
        </section>
      </div>

      <div class="order-safety"><ShieldCheck :size="16" /> 请在图书馆、食堂等校内公共场所当面交接并核验物品；核销码等同完成凭证，请勿提前出示给他人。</div>
    </template>
  </div>
</template>
