import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { createCampusRouter, resolveLoginTarget } from '../src/router'
import { useAuthStore, type UserRole } from '../src/stores/auth'
import * as authApi from '../src/api/auth'
import { deferred } from './deferred'

function makeRouter(role?: UserRole, authStatus = 0) {
  const pinia = createPinia()
  const auth = useAuthStore(pinia)
  vi.spyOn(auth, 'restoreSession').mockResolvedValue(undefined)
  if (role) {
    auth.setSession({
      userId: 7, username: 'campuser', realName: '校园用户',
      role, campus: '新校区', creditScore: 100, authStatus,
    })
  }
  return { router: createCampusRouter(pinia, createMemoryHistory()), auth }
}

beforeEach(() => vi.restoreAllMocks())

describe('session-based route access', () => {
  it('opens the login form while the initial session check is pending', async () => {
    const { router, auth } = makeRouter()
    const pending = deferred()
    vi.mocked(auth.restoreSession).mockReturnValue(pending.promise)
    const navigation = router.push('/login')
    try {
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'))
      expect(auth.restoreSession).toHaveBeenCalled()
    } finally {
      pending.resolve()
      await navigation
    }
  })

  it('waits for an unknown identity before entering a protected page', async () => {
    const { router, auth } = makeRouter()
    const pending = deferred()
    vi.mocked(auth.restoreSession).mockReturnValue(pending.promise)
    const navigation = router.push('/profile')
    await vi.waitFor(() => expect(auth.restoreSession).toHaveBeenCalled())
    expect(router.currentRoute.value.name).toBeUndefined()
    pending.resolve()
    await navigation
    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=/profile')
  })

  it('enters the admin workspace after login even if the previous check is still pending', async () => {
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    const router = createCampusRouter(pinia, createMemoryHistory())
    const admin: authApi.AuthSession = {
      userId: 7, userName: 'admin', realName: null, role: 'admin', campus: null,
      creditScore: null, authStatus: null, csrfToken: 'new-session', redirect: '/admin/stats',
    }
    const pending = deferred<authApi.AuthSession>()
    vi.spyOn(authApi, 'getSession').mockReturnValue(pending.promise)
    vi.spyOn(authApi, 'login').mockResolvedValue(admin)
    const restore = auth.restoreSession()
    const target = await auth.signIn({ username: 'admin', password: 'test' })
    const navigation = router.push(target)
    try {
      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('admin-stats'))
    } finally {
      pending.resolve({ ...admin, userId: 1, role: 'student', csrfToken: 'old-session' })
      await Promise.all([restore, navigation])
    }
    expect(auth.user?.role).toBe('admin')
  })

  it('preserves a protected local path for login and keeps public browsing available', async () => {
    const { router } = makeRouter()
    await router.push('/items/book')
    expect(router.currentRoute.value.fullPath).toBe('/items/book')
    await router.push('/profile')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/profile')
  })

  it('keeps an unverified student out of write pages and staff workspaces', async () => {
    const { router } = makeRouter('student')
    await router.push('/publish')
    expect(router.currentRoute.value.path).toBe('/profile')
    expect(router.currentRoute.value.query.verify).toBe('1')
    await router.push('/messages')
    expect(router.currentRoute.value.path).toBe('/profile')
    await router.push('/admin/audit')
    expect(router.currentRoute.value.path).toBe('/')
    await router.push('/club/donation')
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('honors the default destination and only returns to allowed internal routes', async () => {
    const { router, auth } = makeRouter('admin', 1)
    await router.push('/admin/stats')
    expect(router.currentRoute.value.fullPath).toBe('/admin/stats')
    expect(resolveLoginTarget(router, '/admin/audit', '/admin/stats', auth.user)).toBe('/admin/audit')
    expect(resolveLoginTarget(router, '//example.com', '/admin/stats', auth.user)).toBe('/admin/stats')
    expect(resolveLoginTarget(router, '/publish', '/admin/stats', auth.user)).toBe('/admin/stats')
  })
})
