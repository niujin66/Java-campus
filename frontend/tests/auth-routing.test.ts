import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { createCampusRouter, resolveLoginTarget } from '../src/router'
import { useAuthStore, type UserRole } from '../src/stores/auth'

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
