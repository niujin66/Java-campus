import { ref, watch } from 'vue'
import { getReviewEligibility, submitReview, type ReviewEligibility } from '../api/creditModeration'
import type { CreditEntry } from '../api/credit'
import { ApiError } from '../api/http'

const appealLabels = ['待复核', '申诉通过', '申诉驳回']

export function appealAction(entry: Pick<CreditEntry, 'changeValue' | 'appealStatus'>, verified: boolean) {
  return {
    label: entry.appealStatus == null ? '' : appealLabels[entry.appealStatus] ?? '状态待确认',
    canAppeal: verified && entry.changeValue < 0 && entry.appealStatus === null,
  }
}

export function useOrderReview(orderId: () => number) {
  const order = ref<ReviewEligibility>()
  const score = ref(5)
  const content = ref('')
  const tags = ref('')
  const error = ref('')
  const busy = ref(false)
  let revision = 0

  async function load(id: number) {
    const current = ++revision
    order.value = undefined
    score.value = 5
    content.value = ''
    tags.value = ''
    error.value = ''
    busy.value = true
    try {
      const details = await getReviewEligibility(id)
      if (current === revision) order.value = details
    } catch (failure) {
      if (current === revision) error.value = (failure as Error).message
    } finally {
      if (current === revision) busy.value = false
    }
  }

  watch(orderId, load, { immediate: true })

  async function submit() {
    if (busy.value || !order.value?.canReview) return
    const current = revision
    const labels = tags.value.split(/[,，、]/).map(tag => tag.trim()).filter(Boolean)
    if (labels.length > 10 || labels.some(tag => tag.length > 24)) {
      error.value = '最多填写 10 个标签，每个标签最多 24 个字符。'
      return
    }
    busy.value = true
    error.value = ''
    try {
      const saved = await submitReview(order.value.orderId, score.value, content.value, labels)
      if (current === revision && order.value) {
        order.value = { ...order.value, reviewId: saved.reviewId, canReview: false }
      }
    } catch (failure) {
      if (current !== revision) return
      if (failure instanceof ApiError && failure.code === 2009) {
        // 另一窗口已提交，重新读取服务端的评价编号。
        await load(orderId())
      } else if (failure instanceof ApiError && failure.code === 2010) {
        order.value = { ...order.value, canReview: false }
      } else {
        error.value = (failure as Error).message
      }
    } finally {
      if (current === revision) busy.value = false
    }
  }

  return { order, score, content, tags, error, busy, submit }
}
