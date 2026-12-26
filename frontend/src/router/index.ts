import {
  createRouter, createWebHistory, type RouteLocationRaw, type RouteRecordRaw, type Router, type RouterHistory,
} from 'vue-router'
import type { Pinia } from 'pinia'
import { CAMPUS_LOOP_ROUTES, canAccessRoute, type PageRouteMeta } from './routes'
import { useAuthStore, type SessionUserInfo } from '../stores/auth'

const additionalRoutes: PageRouteMeta[] = [
  { pageNo: '', path: '/urgent', name: 'urgent', title: '加急专区', requiresAuth: false },
  { pageNo: '', path: '/donate', name: 'donate', title: '闲置快捐', requiresAuth: false },
  { pageNo: '', path: '/orders', name: 'orders', title: '我的流转', requiresAuth: true, roles: ['student'] },
]

const byName = new Map([...CAMPUS_LOOP_ROUTES, ...additionalRoutes].map(route => [route.name, route]))
const appPage = { render: () => null }
const routes: RouteRecordRaw[] = [
  ...[...byName.values()].map(route => ({
    name: route.name, path: route.path, component: appPage, meta: { requiresAuth: route.requiresAuth },
  })),
  { name: 'not-found', path: '/:pathMatch(.*)*', redirect: { name: 'home' } },
]

function roleHome(session: SessionUserInfo): string {
  if (session.role === 'club') return '/club/donation'
  if (session.role === 'admin') return '/admin/stats'
  return '/'
}

export function createCampusRouter(pinia: Pinia, history: RouterHistory = createWebHistory()) {
  const router = createRouter({
    history,
    routes,
    scrollBehavior: (_to, _from, position) => position ?? { top: 0 },
  })
  const auth = useAuthStore(pinia)

  router.beforeEach(async (to) => {
    const route = byName.get(String(to.name))
    if (!route?.requiresAuth) {
      void auth.restoreSession().catch(() => {})
      return true
    }
    await auth.restoreSession()
    if (!auth.user) return { name: 'login', query: { redirect: to.fullPath } }
    if (!canAccessRoute(route, auth.user.role)) return roleHome(auth.user)
    if (auth.user.role === 'student' && !auth.isVerifiedStudent && !['profile', 'credit-archive'].includes(String(route.name))) {
      return { name: 'profile', query: { verify: '1', redirect: to.fullPath } }
    }
    return true
  })
  return router
}

export function resolveLoginTarget(
  router: Router, redirect: unknown, fallback: string, user: SessionUserInfo | null,
): RouteLocationRaw {
  if (typeof redirect !== 'string' || !redirect.startsWith('/') || /^\/[\/\\]/.test(redirect)) {
    return fallback
  }
  const target = router.resolve(redirect)
  const route = byName.get(String(target.name))
  return route && route.name !== 'login' && canAccessRoute(route, user?.role)
    ? target.fullPath
    : fallback
}
