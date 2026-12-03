import { ref, watch } from 'vue'
import { getCampusCodeCooldown } from '../api/auth'

export function useCampusCodeCooldown(canApply: () => boolean) {
  const seconds = ref(0)
  const checking = ref(false)
  let active = false
  let revision = 0
  let timer: ReturnType<typeof setInterval> | undefined

  function countdown(remaining: number) {
    clearInterval(timer)
    seconds.value = remaining
    if (remaining <= 0) return
    const deadline = Date.now() + remaining * 1000
    timer = setInterval(() => {
      seconds.value = Math.max(0, Math.ceil((deadline - Date.now()) / 1000))
      if (!seconds.value) clearInterval(timer)
    }, 1000)
  }

  async function refresh() {
    if (!active) return
    const request = ++revision
    checking.value = true
    try {
      const { resendAfter } = await getCampusCodeCooldown()
      if (request === revision) countdown(resendAfter)
    } catch {
      // Keep the last known deadline. The send endpoint enforces the cooldown.
    } finally {
      if (request === revision) checking.value = false
    }
  }

  function sent() {
    if (!active) return
    countdown(60)
    void refresh()
  }

  watch(canApply, (enabled, _, onCleanup) => {
    if (!enabled) return
    active = true
    void refresh()
    function onVisibilityChange() {
      if (document.visibilityState === 'visible') void refresh()
    }
    document.addEventListener('visibilitychange', onVisibilityChange)
    onCleanup(() => {
      active = false
      revision++
      checking.value = false
      countdown(0)
      document.removeEventListener('visibilitychange', onVisibilityChange)
    })
  }, { immediate: true })

  return { seconds, checking, sent, refresh }
}
