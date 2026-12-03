import { apiGet, apiPost } from './http'
import type { SessionUserInfo, UserRole } from '../stores/auth'

export interface LoginInput {
  username: string
  password: string
  role?: UserRole
  remember?: boolean
}

export interface AuthSession extends Omit<SessionUserInfo, 'username'> {
  userName: string
  redirect: string
  csrfToken: string
}

export interface CampusIdentity {
  studentNo: string
  campusEmail: string
}

export interface AuthReviewEntry extends CampusIdentity {
  userId: number
  userName: string
  realName: string | null
  campus: string | null
  authStatus: number | null
  authPending: boolean
  submittedAt: string | null
}

interface Page<T> {
  list: T[]
  total: number
  pages: number
  page: number
  pageSize: number
}

export const login = (input: LoginInput) => apiPost<AuthSession>('/login', input)
export const getSession = () => apiGet<AuthSession>('/auth/session')
export const logout = () => apiPost<null>('/logout')

export const getCampusCodeCooldown = () => apiGet<{ resendAfter: number }>('/auth/code')

export const sendCampusCode = (identity: CampusIdentity) =>
  apiPost<{ expiresIn: number }>('/auth/code', identity)

export const verifyCampusCode = (identity: CampusIdentity, code: string) =>
  apiPost<{ authStatus: number; authPending: boolean }>('/auth/verify', { ...identity, code })

export const getPendingCampusAuth = (page: number) =>
  apiGet<Page<AuthReviewEntry>>('/admin/auth/pending', { params: { page, pageSize: 12 } })

export const reviewCampusAuth = (entry: AuthReviewEntry, pass: boolean, remark: string) =>
  apiPost<{ userId: number; authStatus: number }>('/admin/auth/review', { userId: entry.userId, pass, remark }, {
    headers: entry.submittedAt ? { 'X-Auth-Submitted-At': entry.submittedAt } : {},
  })
