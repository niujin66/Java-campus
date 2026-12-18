import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { ApiError, setCsrfToken } from '../api/http'
import { getSession, login, logout, type AuthSession, type LoginInput } from '../api/auth'

export type UserRole = 'student' | 'club' | 'admin'

export interface SessionUserInfo {
  userId: number
  username: string
  realName: string | null
  role: UserRole
  campus: string | null
  creditScore: number | null
  authStatus: number | null
  authPending?: boolean
}

export const useAuthStore = defineStore('auth', () => {
  const user = ref<SessionUserInfo | null>(null)
  let checked = false
  let revision = 0
  let check: Promise<void> | null = null

  const isLoggedIn = computed(() => user.value !== null)
  const isVerifiedStudent = computed(
    () => user.value?.role === 'student' && user.value.authStatus === 1,
  )
  const isClub = computed(() => user.value?.role === 'club')
  const isAdmin = computed(() => user.value?.role === 'admin')

  function setSession(info: SessionUserInfo, csrf?: string) {
    revision++
    check = null
    checked = true
    user.value = info
    if (csrf) {
      setCsrfToken(csrf)
    }
  }

  function clearSession() {
    revision++
    check = null
    checked = true
    user.value = null
    setCsrfToken('')
  }

  function useSession({ userName, csrfToken, redirect: _redirect, ...profile }: AuthSession) {
    setSession({ ...profile, username: userName }, csrfToken)
  }

  function restoreSession(force = false): Promise<void> {
    if (check) return check
    if (checked && !force) return Promise.resolve()
    const before = revision
    const pending = getSession().then(profile => {
      if (before === revision) useSession(profile)
    }).catch(error => {
      if (before === revision && error instanceof ApiError && [1002, 1005].includes(error.code)) {
        clearSession()
      } else if (force && before === revision) {
        throw error
      }
    }).finally(() => {
      if (check === pending) check = null
    })
    check = pending
    return pending
  }

  async function signIn(input: LoginInput) {
    const profile = await login(input)
    useSession(profile)
    return profile.redirect
  }

  async function signOut() {
    try {
      await logout()
    } catch (error) {
      if (!(error instanceof ApiError) || ![1002, 1005].includes(error.code)) throw error
    }
    clearSession()
  }

  return {
    user,
    isLoggedIn,
    isVerifiedStudent,
    isClub,
    isAdmin,
    setSession,
    clearSession,
    restoreSession,
    signIn,
    signOut,
  }
})
