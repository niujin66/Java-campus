import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, ref } from 'vue'
import * as api from '../src/api/creditModeration'
import { ApiError } from '../src/api/http'
import { appealAction, useOrderReview } from '../src/lib/credit'
import { deferred } from './deferred'

const eligible = {
  orderId: 11, orderNo: 'A11', orderStatus: 3, otherUserId: 9,
  deadline: '2026-12-26T12:00:00', reviewId: null, canReview: true,
}

const scopes: ReturnType<typeof effectScope>[] = []

async function openReview() {
  vi.spyOn(api, 'getReviewEligibility').mockResolvedValue({ ...eligible })
  const id = ref(11)
  const scope = effectScope()
  scopes.push(scope)
  const form = scope.run(() => useOrderReview(() => id.value))!
  await vi.waitFor(() => expect(form.order.value?.canReview).toBe(true))
  return { id, ...form }
}

afterEach(() => {
  scopes.splice(0).forEach(scope => scope.stop())
  vi.restoreAllMocks()
})

describe('履约评价', () => {
  it('提交成功后显示服务端编号并禁止再提交', async () => {
    const form = await openReview()
    const send = vi.spyOn(api, 'submitReview').mockResolvedValue({ reviewId: 7 })
    await form.submit()
    await form.submit()
    expect(send).toHaveBeenCalledOnce()
    expect(form.order.value).toMatchObject({ reviewId: 7, canReview: false })
  })

  it('另一窗口已经评价时重新读取订单并关闭表单', async () => {
    const form = await openReview()
    vi.mocked(api.getReviewEligibility).mockResolvedValueOnce({ ...eligible, canReview: false, reviewId: 8 })
    const send = vi.spyOn(api, 'submitReview').mockRejectedValue(new ApiError(2009, '重复评价'))
    await form.submit()
    await form.submit()
    expect(send).toHaveBeenCalledOnce()
    expect(form.order.value).toMatchObject({ canReview: false, reviewId: 8 })
  })

  it('打开后过期时停止提交，普通网络失败仍可重试', async () => {
    const form = await openReview()
    const send = vi.spyOn(api, 'submitReview').mockRejectedValueOnce(new Error('连接中断'))
      .mockRejectedValueOnce(new ApiError(2010, '评价超时'))
    form.content.value = '按时交接'
    await form.submit()
    expect(form.content.value).toBe('按时交接')
    expect(form.order.value?.canReview).toBe(true)
    await form.submit()
    await form.submit()
    expect(send).toHaveBeenCalledTimes(2)
    expect(form.order.value?.canReview).toBe(false)
  })

  it('阻止连点，上一单迟到的响应不会覆盖新单', async () => {
    const form = await openReview()
    const pending = deferred<{ reviewId: number }>()
    const send = vi.spyOn(api, 'submitReview').mockReturnValue(pending.promise)
    form.tags.value = '准时， 守信、好沟通'
    form.score.value = 4
    const submitting = form.submit()
    await form.submit()
    expect(send).toHaveBeenCalledOnce()
    expect(send).toHaveBeenCalledWith(11, 4, '', ['准时', '守信', '好沟通'])
    vi.mocked(api.getReviewEligibility).mockResolvedValueOnce({ ...eligible, orderId: 12 })
    form.id.value = 12
    await vi.waitFor(() => expect(form.order.value?.orderId).toBe(12))
    pending.resolve({ reviewId: 7 })
    await submitting
    expect(form.order.value).toMatchObject({ orderId: 12, canReview: true, reviewId: null })
  })
})

describe('积分申诉', () => {
  it.each([[0, '待复核'], [1, '申诉通过'], [2, '申诉驳回']] as const)('状态 %i 不再显示申诉入口', (appealStatus, label) => {
    expect(appealAction({ changeValue: -15, appealStatus }, true)).toEqual({ label, canAppeal: false })
  })

  it('仅已认证学生可对明确未申诉的扣分发起申诉', () => {
    const deduction = { changeValue: -15, appealStatus: null }
    expect(appealAction(deduction, true).canAppeal).toBe(true)
    expect(appealAction(deduction, false).canAppeal).toBe(false)
    expect(appealAction({ changeValue: 3, appealStatus: null }, true).canAppeal).toBe(false)
    expect(appealAction({ changeValue: -15 }, true).canAppeal).toBe(false)
  })
})
