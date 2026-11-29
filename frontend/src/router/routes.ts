import type { UserRole } from '../stores/auth'

export interface PageRouteMeta {
  pageNo: string
  path: string
  name: string
  title: string
  requiresAuth: boolean
  roles?: UserRole[]
}

/**
 * 严格对齐《概要设计说明书 V1.5》与《UI 设计稿 V1.5》的 20 个页面路由契约
 */
export const CAMPUS_LOOP_ROUTES: PageRouteMeta[] = [
  { pageNo: '01', path: '/login', name: 'login', title: '登录与校园认证', requiresAuth: false },
  { pageNo: '02', path: '/', name: 'home', title: '首页广场与推荐', requiresAuth: false },
  { pageNo: '03', path: '/search', name: 'search', title: '物品检索与筛选', requiresAuth: false },
  { pageNo: '04', path: '/items/:id', name: 'item-detail', title: '物品详情', requiresAuth: false },
  { pageNo: '05', path: '/publish', name: 'publish', title: '发布闲置（单件/批量/加急）', requiresAuth: true, roles: ['student'] },
  { pageNo: '06', path: '/my-items', name: 'my-items', title: '我的闲置', requiresAuth: true, roles: ['student'] },
  { pageNo: '07', path: '/orders/create/:itemId', name: 'order-create', title: '发起流转', requiresAuth: true, roles: ['student'] },
  { pageNo: '08', path: '/orders/:id', name: 'order-detail', title: '流转单详情', requiresAuth: true, roles: ['student'] },
  { pageNo: '09', path: '/orders/:id/appoint', name: 'order-appoint', title: '预约面交与扫码核销', requiresAuth: true, roles: ['student'] },
  { pageNo: '10', path: '/skills', name: 'skill-hall', title: '技能交换大厅', requiresAuth: false },
  { pageNo: '11', path: '/skills/:id', name: 'skill-detail', title: '技能详情与互补匹配', requiresAuth: true },
  { pageNo: '12', path: '/donations/apply/:itemId', name: 'donation-apply', title: '闲置快捐申请', requiresAuth: true, roles: ['student'] },
  { pageNo: '13', path: '/club/donation', name: 'club-donation', title: '社团捐赠审核与发放台账', requiresAuth: true, roles: ['club', 'admin'] },
  { pageNo: '14', path: '/credit', name: 'credit-archive', title: '诚信积分档案', requiresAuth: true },
  { pageNo: '15', path: '/messages', name: 'messages', title: '独立消息与交易报价中心', requiresAuth: true },
  { pageNo: '16', path: '/admin/stats', name: 'admin-stats', title: '运营统计分析看板', requiresAuth: true, roles: ['admin'] },
  { pageNo: '17', path: '/admin/audit', name: 'admin-audit', title: '后台审核与违规治理台', requiresAuth: true, roles: ['admin'] },
  { pageNo: '18', path: '/activities', name: 'activities', title: '换物集市与主题活动', requiresAuth: false },
  { pageNo: '19', path: '/profile', name: 'profile', title: '个人中心与安全设置', requiresAuth: true },
  { pageNo: '20', path: '/donations/cert/:id', name: 'donation-cert', title: '捐赠电子凭证与公开验真', requiresAuth: false },
]

export function canAccessRoute(route: PageRouteMeta, role?: UserRole | null): boolean {
  if (!route.requiresAuth) {
    return true
  }
  if (!role) {
    return false
  }
  if (!route.roles || route.roles.length === 0) {
    return true
  }
  return route.roles.includes(role)
}
