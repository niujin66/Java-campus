import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getPendingCampusAuth, reviewCampusAuth, type AuthReviewEntry } from '../src/api/auth'
import { ApiError } from '../src/api/http'
import { useIdentityReviewQueue } from '../src/views/useIdentityReviewQueue'
import { deferred } from './deferred'

vi.mock('../src/api/auth', () => ({ getPendingCampusAuth: vi.fn(), reviewCampusAuth: vi.fn() }))

const entry: AuthReviewEntry = {
  userId: 7, userName: 'student', realName: null, studentNo: '123456', campusEmail: 'student@csu.edu.cn',
  authStatus: 0, authPending: true, campus: null, submittedAt: '2026-12-03T10:00:00',
}
const list = vi.mocked(getPendingCampusAuth)
const decide = vi.mocked(reviewCampusAuth)
const firstPage = { list: [entry], total: 13, pages: 2, page: 1, pageSize: 12 }

async function editing() {
  list.mockResolvedValueOnce(firstPage)
  const state = useIdentityReviewQueue()
  await state.load()
  state.select(entry)
  state.remark.value = '已核对资料'
  return state
}

beforeEach(() => vi.resetAllMocks())

describe('admin identity review', () => {
  it('closes the previous page’s decision form when paging', async () => {
    const state = await editing()
    list.mockResolvedValueOnce({ ...firstPage, page: 2, list: [{ ...entry, userId: 8 }] })
    await state.load(2)
    expect(state.selected.value).toBeNull()
    expect(state.remark.value).toBe('')
    await state.review(true)
    expect(decide).not.toHaveBeenCalled()
  })

  it('keeps the draft for the same submission and discards it when the student reapplies', async () => {
    const state = await editing()
    list.mockResolvedValueOnce({ ...firstPage, list: [{ ...entry }] })
    await state.load()
    expect(state.remark.value).toBe('已核对资料')
    expect(state.selected.value?.userId).toBe(entry.userId)
    list.mockResolvedValueOnce({ ...firstPage, list: [{ ...entry, submittedAt: '2026-12-03T11:00:00' }] })
    await state.load()
    expect(state.selected.value).toBeNull()
    expect(state.remark.value).toBe('')
  })

  it('keeps the saved decision visible and retries only the list after a refresh failure', async () => {
    const state = await editing()
    decide.mockResolvedValueOnce({ userId: entry.userId, authStatus: 1 })
    list.mockRejectedValueOnce(new Error('network'))
    await state.review(true)
    expect(state.feedback.value).toBe('已通过身份核对')
    expect(state.error.value).toBeTruthy()
    expect(state.queue.value).toBeNull()
    expect(state.selected.value).toBeNull()
    list.mockResolvedValueOnce({ ...firstPage, total: 0, pages: 0, list: [] })
    await state.load()
    expect(state.queue.value?.total).toBe(0)
    expect(state.error.value).toBe('')
    expect(decide).toHaveBeenCalledTimes(1)
  })

  it('keeps a draft during a failed refresh but requires a fresh list before submitting', async () => {
    const state = await editing()
    list.mockRejectedValueOnce(new Error('network'))
    await state.load()
    await state.review(true)
    expect(decide).not.toHaveBeenCalled()
    list.mockResolvedValueOnce(firstPage)
    await state.load()
    expect(state.remark.value).toBe('已核对资料')
    decide.mockRejectedValueOnce(new ApiError(2005, '申请状态已变化'))
    list.mockResolvedValueOnce({ ...firstPage, list: [], total: 0, pages: 0 })
    await state.review(false)
    expect(state.selected.value).toBeNull()
    expect(state.remark.value).toBe('')
    expect(decide).toHaveBeenCalledExactlyOnceWith(entry, false, '已核对资料')
  })

  it('retries the requested page after a navigation failure', async () => {
    const state = await editing()
    list.mockRejectedValueOnce(new Error('network'))
    await state.load(2)
    expect(state.selected.value).toBeNull()
    list.mockResolvedValueOnce({ ...firstPage, page: 2 })
    await state.load()
    expect(list).toHaveBeenLastCalledWith(2)
    expect(state.queue.value?.page).toBe(2)
  })

  it('ignores duplicate clicks and preserves the draft when the decision fails', async () => {
    const state = await editing()
    const pending = deferred<void>()
    decide.mockImplementationOnce(async () => {
      await pending.promise
      throw new ApiError(3001, '服务暂不可用')
    })
    const decision = state.review(false)
    await state.review(false)
    await state.load()
    pending.resolve()
    await decision
    expect(decide).toHaveBeenCalledTimes(1)
    expect(list).toHaveBeenCalledTimes(1)
    expect(state.selected.value).toEqual(entry)
    expect(state.remark.value).toBe('已核对资料')
    expect(state.error.value).toBe('服务暂不可用')
    expect(state.busy.value).toBe(false)
  })
})
