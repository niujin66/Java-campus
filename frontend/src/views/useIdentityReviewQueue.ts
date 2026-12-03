import { ref, shallowRef } from 'vue'
import { getPendingCampusAuth, reviewCampusAuth, type AuthReviewEntry } from '../api/auth'
import { ApiError } from '../api/http'

export function useIdentityReviewQueue() {
  const queue = shallowRef<Awaited<ReturnType<typeof getPendingCampusAuth>> | null>(null)
  const selected = shallowRef<AuthReviewEntry | null>(null)
  const remark = ref('')
  const busy = ref(false)
  const error = ref('')
  const feedback = ref('')
  let requestedPage = 1

  function select(entry: AuthReviewEntry | null) {
    selected.value = entry
    remark.value = ''
    error.value = ''
    feedback.value = ''
  }

  async function fetchPage(target: number) {
    if (target !== requestedPage) select(null)
    requestedPage = target
    try {
      queue.value = await getPendingCampusAuth(target)
    } catch {
      queue.value = null
      error.value = '队列暂时无法加载，请点击“刷新队列”重试。'
      return
    }
    requestedPage = queue.value.page
    const previous = selected.value
    if (previous) {
      const current = queue.value.list.find(entry =>
        entry.userId === previous.userId && entry.submittedAt !== null && entry.submittedAt === previous.submittedAt)
      if (current) {
        selected.value = current
      } else {
        select(null)
        feedback.value = '原申请已变更，请在最新队列中重新选择。'
      }
    }
  }

  async function load(target = requestedPage) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    feedback.value = ''
    try {
      await fetchPage(target)
    } finally {
      busy.value = false
    }
  }

  async function review(pass: boolean) {
    if (!selected.value || !queue.value || busy.value) return
    if (!pass && !remark.value.trim()) {
      error.value = '请填写驳回原因'
      return
    }
    const entry = selected.value
    busy.value = true
    error.value = ''
    feedback.value = ''
    try {
      let outcome: string
      try {
        await reviewCampusAuth(entry, pass, remark.value.trim())
        outcome = pass ? '已通过身份核对' : '已驳回身份申请'
      } catch (failure) {
        if (!(failure instanceof ApiError && failure.code === 2005)) {
          error.value = failure instanceof Error ? failure.message : '身份复核失败'
          return
        }
        outcome = failure.message
      }
      select(null)
      feedback.value = outcome
      await fetchPage(requestedPage)
    } finally {
      busy.value = false
    }
  }

  return { queue, selected, remark, busy, error, feedback, load, select, review }
}
