import { effectScope, nextTick, ref, type EffectScope } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { getCampusCodeCooldown } from '../src/api/auth'
import { useCampusCodeCooldown } from '../src/components/useCampusCodeCooldown'
import { deferred } from './deferred'

vi.mock('../src/api/auth', () => ({ getCampusCodeCooldown: vi.fn() }))
const query = vi.mocked(getCampusCodeCooldown)
let scope: EffectScope
let tab: EventTarget & { visibilityState: string }

beforeEach(() => {
  vi.useFakeTimers()
  query.mockReset()
  scope = effectScope()
  tab = Object.assign(new EventTarget(), { visibilityState: 'visible' })
  vi.stubGlobal('document', tab)
})
afterEach(() => {
  scope.stop()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('campus code resend countdown', () => {
  it('restores the server deadline and stops the timer when the code can be resent', async () => {
    query.mockResolvedValue({ resendAfter: 3 })
    const state = scope.run(() => useCampusCodeCooldown(() => true))!
    expect(state.checking.value).toBe(true)
    await nextTick()
    expect(state.seconds.value).toBe(3)
    await vi.advanceTimersByTimeAsync(1000)
    expect(state.seconds.value).toBe(2)
    await vi.advanceTimersByTimeAsync(2000)
    expect(state.seconds.value).toBe(0)
    expect(vi.getTimerCount()).toBe(0)
    expect(query).toHaveBeenCalledTimes(1)
  })

  it('rechecks when returning to a tab but skips pending and verified applications', async () => {
    const canApply = ref(false)
    query.mockResolvedValueOnce({ resendAfter: 0 }).mockResolvedValueOnce({ resendAfter: 22 })
    const state = scope.run(() => useCampusCodeCooldown(() => canApply.value))!
    expect(query).not.toHaveBeenCalled()
    canApply.value = true
    await nextTick()
    tab.visibilityState = 'hidden'
    tab.dispatchEvent(new Event('visibilitychange'))
    expect(query).toHaveBeenCalledTimes(1)
    tab.visibilityState = 'visible'
    tab.dispatchEvent(new Event('visibilitychange'))
    await nextTick()
    expect(state.seconds.value).toBe(22)
    canApply.value = false
    await nextTick()
    tab.dispatchEvent(new Event('visibilitychange'))
    expect(query).toHaveBeenCalledTimes(2)
    expect(vi.getTimerCount()).toBe(0)
  })

  it('ignores an older status response after a successful send', async () => {
    const earlier = deferred<{ resendAfter: number }>()
    query.mockReturnValueOnce(earlier.promise).mockResolvedValueOnce({ resendAfter: 47 })
    const state = scope.run(() => useCampusCodeCooldown(() => true))!
    state.sent()
    expect(state.seconds.value).toBe(60)
    await nextTick()
    earlier.resolve({ resendAfter: 0 })
    await nextTick()
    expect(state.seconds.value).toBe(47)
    expect(state.checking.value).toBe(false)
  })

  it('preserves a confirmed send when the status service is temporarily unavailable', async () => {
    query.mockRejectedValue(new Error('offline'))
    const state = scope.run(() => useCampusCodeCooldown(() => true))!
    await nextTick()
    expect(state.checking.value).toBe(false)
    expect(state.seconds.value).toBe(0)
    state.sent()
    await vi.advanceTimersByTimeAsync(4000)
    expect(state.seconds.value).toBe(56)
    expect(state.checking.value).toBe(false)
  })

  it('ignores late responses after leaving the form', async () => {
    const pending = deferred<{ resendAfter: number }>()
    query.mockReturnValueOnce(pending.promise)
    const state = scope.run(() => useCampusCodeCooldown(() => true))!
    scope.stop()
    pending.resolve({ resendAfter: 16 })
    state.sent()
    await nextTick()
    expect(state.seconds.value).toBe(0)
    expect(query).toHaveBeenCalledTimes(1)
    expect(vi.getTimerCount()).toBe(0)
  })
})
