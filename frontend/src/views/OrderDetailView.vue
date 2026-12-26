<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertCircle, ArrowLeft, ArrowLeftRight, BadgeCheck, CalendarClock, Check, CheckCircle2,
  ChevronRight, Circle, Clock3, HandHeart, History, Info, Loader2, Lock, MapPin,
  Package, RefreshCw, ShieldCheck, UserRound, XCircle,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  cancelOrder,
  completeSkill,
  confirmOrder,
  fetchOrderDetail,
  finishOrder,
  orderStatusLabel,
  settlementLabel,
  skillProgressLabel,
  SKILL_PROGRESS_LABELS,
  type OrderDetail,
  type SkillCompleteAction,
} from '../api/order'
import { APPOINT_VERSION_INVALID_HINT, SKILL_NOT_READY_HINT } from '../lib/appoint'
import OrderReviewView from './OrderReviewView.vue'

const props = defineProps<{ orderId?: string | number }>()

const emit = defineEmits<{
  back: []
  toast: [text: string]
  refreshed: [order: OrderDetail]
}>()

const route = useRoute()
const router = useRouter()

const order = ref<OrderDetail | null>(null)
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const actionNotice = ref('')
const pendingAction = ref('')
const cancelOpen = ref(false)
const cancelReason = ref('')

const routeOrderId = computed(() => String(route.params.id ?? ''))
const activeOrderId = computed(() => String(props.orderId ?? routeOrderId.value ?? ''))
/** 模板里统一用非空视图对象，避免在嵌套分支里反复判空。 */
const orderView = computed<OrderDetail | null>(() => order.value)

const statusText = computed(() => orderStatusLabel(order.value?.orderStatus))
const settlementText = computed(() => settlementLabel(order.value?.settlement))
const roleText = computed(() => {
  switch (order.value?.actorRole) {
    case 'from': return '我是发起方'
    case 'to': return '我是物品所有者'
    case 'provider': return '我是技能交付方'
    case 'admin': return '管理员视角'
    default: return '角色未知'
  }
})
const isSkill = computed(() => order.value?.settlement === 'skill')

/** 按钮可见性完全依赖后端返回的 actorRole + orderStatus + settlement + serviceProgress */
const canConfirm = computed(() => order.value?.orderStatus === 0
  && (order.value?.actorRole === 'to' || order.value?.actorRole === 'provider'))
const canCancel = computed(() => order.value?.orderStatus === 0
  || order.value?.orderStatus === 1
  || order.value?.orderStatus === 2)
const canFinish = computed(() => order.value?.orderStatus === 2)
/** 后端 completeSkill 接受 order_status ∈ {1,2}，前端保持同宽，避免待面交(2)时按钮消失 */
const skillDeliveryOpen = computed(() => order.value?.orderStatus === 1 || order.value?.orderStatus === 2)
const canSubmitSkill = computed(() => isSkill.value
  && order.value?.actorRole === 'provider'
  && order.value?.serviceProgress === 0
  && skillDeliveryOpen.value)
const canConfirmSkill = computed(() => isSkill.value
  && order.value?.actorRole === 'from'
  && order.value?.serviceProgress === 1
  && skillDeliveryOpen.value)
const hasActions = computed(() => canConfirm.value || canCancel.value || canFinish.value
  || canSubmitSkill.value || canConfirmSkill.value)
const isClosed = computed(() => {
  const status = order.value?.orderStatus
  return status === 3 || status === 4 || status === 5
})
/** UI 09 预约面交入口：已确认(1) 或 待面交(2) 时可见 */
const showAppointEntry = computed(() => order.value?.orderStatus === 1 || order.value?.orderStatus === 2)
/** 技能单未完成交付确认（serviceProgress≠2）时入口禁用并给出提示 */
const appointEntryBlocked = computed(() => isSkill.value && order.value?.serviceProgress !== 2)

const progress = computed(() => order.value?.serviceProgress ?? 0)
const progressLabel = computed(() => skillProgressLabel(order.value?.serviceProgress))
const progressPercent = computed(() => `${Math.min(100, Math.max(0, (progress.value / 2) * 100))}%`)
const progressSteps = computed(() => [0, 1, 2].map(step => ({
  step,
  label: SKILL_PROGRESS_LABELS[step],
  done: progress.value > step,
  current: progress.value === step,
})))

const timelineSteps = computed(() => {
  const status = order.value?.orderStatus ?? 0
  const names = ['待确认', '已确认', '待面交', '已完成']
  return names.map((name, index) => ({
    name,
    done: status === 3 ? true : index < status,
    current: status === 3 ? index === 3 : index === status,
  }))
})

function describeError(error: unknown): { text: string; hint: string } {
  if (error instanceof ApiError) {
    if (error.code === 1003) return { text: error.message || '当前身份无权执行该操作', hint: '本单仅允许参与方在权限范围内操作。' }
    if (error.code === 2012) return { text: error.message || '流转单已结束，无法再操作', hint: '已完成 / 已取消 / 已违约的流转单不可变更。' }
    if (error.code === 2005) return { text: error.message || '当前状态不允许该操作', hint: '请刷新页面确认最新状态与进度。' }
    if (error.code === 2001) return { text: error.message || '流转单不存在', hint: '可能已被删除，返回列表查看其他流转单。' }
    if (error.code === 1002 || error.code === 1005) return { text: error.message || '登录状态已失效', hint: '请重新登录后查看。' }
    return { text: error.message || '操作失败，请稍后重试', hint: '' }
  }
  return { text: error instanceof Error ? error.message : '网络或系统繁忙，请稍后重试', hint: '' }
}

function applyOrder(next: OrderDetail, notice = '') {
  order.value = next
  actionError.value = ''
  actionNotice.value = notice
  emit('refreshed', next)
}

async function load() {
  const id = Number(activeOrderId.value)
  if (!Number.isSafeInteger(id) || id <= 0) {
    loadError.value = '流转单编号无效，无法加载详情。'
    order.value = null
    return
  }
  if (loading.value) return
  loading.value = true
  loadError.value = ''
  try {
    order.value = await fetchOrderDetail(id)
  } catch (error) {
    order.value = null
    loadError.value = describeError(error).text
  } finally {
    loading.value = false
  }
}

async function runAction(key: string, action: () => Promise<OrderDetail>, notice: string) {
  if (pendingAction.value) return
  pendingAction.value = key
  actionError.value = ''
  actionNotice.value = ''
  try {
    const next = await action()
    applyOrder(next, notice)
    emit('toast', notice)
  } catch (error) {
    const described = describeError(error)
    actionError.value = described.hint ? `${described.text}（${described.hint}）` : described.text
  } finally {
    pendingAction.value = ''
  }
}

function currentId(): number {
  return Number(activeOrderId.value)
}

function onConfirm() {
  void runAction('confirm', () => confirmOrder(currentId()), '已确认接单，流转单进入已确认状态。')
}

function onFinish() {
  void runAction('finish', () => finishOrder(currentId()), '已完成面交，流转单标记为已完成。')
}

function onSkillComplete(action: SkillCompleteAction) {
  const notice = action === 'submit' ? '已提交技能交付，等待对方确认。' : '已确认对方交付，技能流转完成。'
  void runAction(`skill-${action}`, () => completeSkill(currentId(), action), notice)
}

function openCancel() {
  cancelReason.value = ''
  cancelOpen.value = true
}

function submitCancel() {
  const reason = cancelReason.value.trim()
  cancelOpen.value = false
  void runAction('cancel', () => cancelOrder(currentId(), reason || undefined), '流转单已取消，物品锁定同步释放。')
}

function goBack() {
  emit('back')
}

/** 进入 UI 09「预约面交与现场核销」页 */
function goAppoint() {
  if (!order.value || appointEntryBlocked.value) return
  void router.push({ name: 'order-appoint', params: { id: String(order.value.orderId) } }).catch(() => undefined)
}

onMounted(() => { void load() })
watch(activeOrderId, () => { void load() })
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="goBack"><ArrowLeft :size="17" /> 返回我的流转</button>
      <ChevronRight :size="14" />
      <span>流转单详情</span>
      <ChevronRight :size="14" />
      <span class="current">{{ order?.orderNo || `#${activeOrderId}` }}</span>
    </div>

    <div v-if="loading && !orderView" class="order-state" role="status">
      <Loader2 :size="28" class="order-spin" />
      <p>正在加载流转单…</p>
    </div>

    <div v-else-if="loadError && !orderView" class="order-state" role="alert">
      <AlertCircle :size="30" />
      <h2>流转单加载失败</h2>
      <p>{{ loadError }}</p>
      <div class="order-state-actions">
        <button class="btn-outline-blue" type="button" @click="goBack">返回我的流转</button>
        <button class="btn-blue" type="button" @click="load"><RefreshCw :size="16" /> 重新加载</button>
      </div>
    </div>

    <template v-else-if="orderView">
      <div class="order-detail-head">
        <div>
          <span class="section-eyebrow">ORDER {{ orderView.orderNo || `#${orderView.orderId}` }}</span>
          <h1>流转单详情</h1>
          <p>单号 {{ orderView.orderNo || '—' }} · 创建于 {{ orderView.createTime || '—' }}</p>
        </div>
        <div class="order-head-badges">
          <span class="order-status" :class="{ done: orderView.orderStatus === 3, cancelled: orderView.orderStatus === 4 || orderView.orderStatus === 5 }">
            {{ statusText }}
          </span>
          <span class="order-settlement" :class="{ skill: isSkill }">
            <HandHeart v-if="isSkill" :size="14" /><ArrowLeftRight v-else :size="14" />
            {{ settlementText }}
          </span>
          <span class="role-chip"><UserRound :size="14" /> {{ roleText }}</span>
        </div>
      </div>

      <div class="order-timeline">
        <div v-if="orderView.orderStatus === 4 || orderView.orderStatus === 5" class="order-timeline-closed">
          <XCircle :size="18" />
          <span>{{ statusText }}<template v-if="orderView.closeReason"> · {{ orderView.closeReason }}</template></span>
        </div>
        <template v-else>
          <div v-for="step in timelineSteps" :key="step.name" class="order-timeline-step" :class="{ complete: step.done, current: step.current }">
            <CheckCircle2 v-if="step.done" :size="17" />
            <Circle v-else :size="17" />
            <span>{{ step.name }}</span>
          </div>
        </template>
      </div>

      <div v-if="actionError" class="form-error" role="alert"><AlertCircle :size="17" /> {{ actionError }}</div>
      <div v-if="actionNotice" class="order-success" role="status"><Check :size="17" /> {{ actionNotice }}</div>

      <div class="order-detail-grid">
        <section class="order-panel">
          <h2><ArrowLeftRight :size="18" /> 流转信息</h2>
          <dl class="order-facts">
            <div><dt>流转单号</dt><dd>{{ orderView.orderNo || '—' }}</dd></div>
            <div><dt>orderStatus</dt><dd>{{ orderView.orderStatus }} · {{ statusText }}</dd></div>
            <div><dt>tradeMode</dt><dd>{{ orderView.tradeMode || '—' }}</dd></div>
            <div><dt>settlement</dt><dd>{{ orderView.settlement || '—' }} · {{ settlementText }}</dd></div>
            <div><dt>目标物品 itemId</dt><dd>{{ orderView.itemId ?? '—' }}</dd></div>
            <div><dt>换取物 offerItemId</dt><dd>{{ orderView.offerItemId ?? '未占用换取物' }}</dd></div>
            <div><dt>成交金额 dealPrice</dt><dd>{{ orderView.dealPrice === null || orderView.dealPrice === undefined ? '未约定' : `¥${orderView.dealPrice}` }}</dd></div>
            <div><dt>完成时间 finishTime</dt><dd>{{ orderView.finishTime || '—' }}</dd></div>
          </dl>
        </section>

        <section class="order-panel">
          <h2><UserRound :size="18" /> 参与双方</h2>
          <dl class="order-facts">
            <div><dt>发起方 fromUserId</dt><dd>{{ orderView.fromUserId ?? '—' }}</dd></div>
            <div><dt>物品所有方 toUserId</dt><dd>{{ orderView.toUserId ?? '—' }}</dd></div>
            <div><dt>技能交付方 serviceProviderId</dt><dd>{{ orderView.serviceProviderId ?? '—' }}</dd></div>
            <div><dt>我在本单的角色 actorRole</dt><dd><span class="order-role">{{ orderView.actorRole ?? '未知' }}</span> · {{ roleText }}</dd></div>
          </dl>
          <p class="order-panel-note"><Info :size="15" /> 按钮权限由后端返回的 actorRole 与状态共同决定，前端不自行比较 userId。</p>
        </section>

        <section class="order-panel">
          <h2><Lock :size="18" /> 物品锁定</h2>
          <div v-if="orderView.lockedItems?.length" class="order-lock-chips">
            <span v-for="lockedId in orderView.lockedItems" :key="lockedId"><Package :size="14" /> itemId {{ lockedId }}</span>
          </div>
          <p v-else class="order-panel-empty"><Package :size="15" /> 当前没有锁定的物品（订单取消后锁定会自动释放）。</p>
        </section>

        <section class="order-panel">
          <h2><MapPin :size="18" /> 面交约定</h2>
          <dl class="order-facts">
            <div><dt>预约时间 appointTime</dt><dd>{{ orderView.appointTime || '尚未预约' }}</dd></div>
            <div><dt>面交地点 appointPlace</dt><dd>{{ orderView.appointPlace || '尚未预约' }}</dd></div>
            <div><dt>预约版本 appointVersion</dt><dd>{{ orderView.appointVersion ?? '—' }}</dd></div>
          </dl>
          <p class="order-panel-note"><CalendarClock :size="15" /> 预约面交与扫码核销在「预约面交」页完成，本页不展示核销码。</p>
          <div v-if="showAppointEntry" class="order-appoint-entry">
            <button class="btn-blue" type="button" :disabled="appointEntryBlocked" @click="goAppoint">
              <CalendarClock :size="17" /> 预约面交 / 改约 / 扫码核销 →
            </button>
            <p v-if="appointEntryBlocked" class="order-panel-note"><Info :size="15" /> {{ SKILL_NOT_READY_HINT }}，请先在本页「技能互助进度」完成服务交付确认。</p>
            <p v-else class="order-panel-note"><Info :size="15" /> {{ APPOINT_VERSION_INVALID_HINT }}。</p>
          </div>
        </section>

        <section v-if="isSkill" class="order-panel">
          <h2><HandHeart :size="18" /> 技能互助进度</h2>
          <div class="order-progress-head">
            <strong>{{ progress }} / 2 · {{ progressLabel }}</strong>
            <span>serviceProgress</span>
          </div>
          <div class="order-progress-bar" role="progressbar" :aria-valuenow="progress" aria-valuemin="0" aria-valuemax="2" :aria-label="`技能交付进度 ${progressLabel}`">
            <span :style="{ width: progressPercent }" />
          </div>
          <div class="order-progress-steps">
            <div v-for="step in progressSteps" :key="step.step" :class="{ complete: step.done, current: step.current }">
              <CheckCircle2 v-if="step.done" :size="17" />
              <Circle v-else :size="17" />
              <span>{{ step.step }} · {{ step.label }}</span>
            </div>
          </div>
          <dl class="order-facts">
            <div><dt>技能服务内容</dt><dd>{{ orderView.serviceTerms || '—' }}</dd></div>
            <div><dt>期望交付截止 serviceDue</dt><dd>{{ orderView.serviceDue || '未约定' }}</dd></div>
            <div><dt>交付方式 serviceDelivery</dt><dd>{{ orderView.serviceDelivery || '未约定' }}</dd></div>
          </dl>
        </section>
      </div>

      <div class="order-action-bar">
        <div v-if="isClosed" class="order-action-hint">
          <History :size="17" /> 流转单已{{ statusText }}，不可再发起操作。
        </div>
        <div v-else-if="!hasActions" class="order-action-hint">
          <Clock3 :size="17" /> 当前角色（{{ roleText }}）在此状态下暂无可用操作，请等待对方处理。
        </div>
        <div class="order-action-buttons">
          <button v-if="canConfirm" class="btn-blue" type="button" :disabled="!!pendingAction" @click="onConfirm">
            <Loader2 v-if="pendingAction === 'confirm'" :size="17" class="order-spin" /><BadgeCheck v-else :size="17" /> 确认接单
          </button>
          <button v-if="canSubmitSkill" class="btn-blue" type="button" :disabled="!!pendingAction" @click="onSkillComplete('submit')">
            <Loader2 v-if="pendingAction === 'skill-submit'" :size="17" class="order-spin" /><HandHeart v-else :size="17" /> 提交交付
          </button>
          <button v-if="canConfirmSkill" class="btn-blue" type="button" :disabled="!!pendingAction" @click="onSkillComplete('confirm')">
            <Loader2 v-if="pendingAction === 'skill-confirm'" :size="17" class="order-spin" /><CheckCircle2 v-else :size="17" /> 确认交付
          </button>
          <button v-if="canFinish" class="btn-blue" type="button" :disabled="!!pendingAction" @click="onFinish">
            <Loader2 v-if="pendingAction === 'finish'" :size="17" class="order-spin" /><Check v-else :size="17" /> 确认完成
          </button>
          <button v-if="canCancel" class="btn-outline-blue" type="button" :disabled="!!pendingAction" @click="openCancel">
            <Loader2 v-if="pendingAction === 'cancel'" :size="17" class="order-spin" /><XCircle v-else :size="17" /> 取消流转
          </button>
          <button class="btn-outline-blue" type="button" :disabled="loading" @click="load"><RefreshCw :size="16" /> 刷新状态</button>
        </div>
      </div>

      <div class="order-safety"><ShieldCheck :size="16" /> 请勿提前转账；线下交接时请核对物品成色与配件，确认无误后再完成流转。</div>

      <OrderReviewView v-if="orderView.orderStatus === 3" :order-id="orderView.orderId" />

      <div v-if="cancelOpen" class="order-cancel-mask" role="dialog" aria-modal="true" aria-label="取消流转单">
        <div class="order-cancel-dialog">
          <h2>取消本次流转？</h2>
          <p>取消后物品锁定会立即释放，对方也会收到流转单关闭的结果。</p>
          <div class="field">
            <label for="cancelReason">取消原因</label>
            <textarea id="cancelReason" v-model="cancelReason" rows="3" maxlength="100" placeholder="可选 · 例如：已与对方约定改天再交换" />
          </div>
          <div class="order-cancel-actions">
            <button class="btn-outline-blue" type="button" @click="cancelOpen = false">再想想</button>
            <button class="btn-blue" type="button" @click="submitCancel">确认取消</button>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
