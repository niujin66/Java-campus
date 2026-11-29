import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { setCsrfToken } from '../api/http'

export type UserRole = 'student' | 'club' | 'admin'

export interface SessionUserInfo {
  userId: number
  username: string
  realName: string
  role: UserRole
  campus: string
  creditScore: number
  authStatus: number
}

export const useAuthStore = defineStore('auth', () => {
  const user = ref<SessionUserInfo | null>(null)

  const isLoggedIn = computed(() => user.value !== null)
  const isVerifiedStudent = computed(
    () => user.value?.role === 'student' && user.value.authStatus === 1,
  )
  const isClub = computed(() => user.value?.role === 'club')
  const isAdmin = computed(() => user.value?.role === 'admin')

  function setSession(info: SessionUserInfo, csrf?: string) {
    user.value = info
    if (csrf) {
      setCsrfToken(csrf)
    }
  }

  function clearSession() {
    user.value = null
    setCsrfToken('')
  }

  return {
    user,
    isLoggedIn,
    isVerifiedStudent,
    isClub,
    isAdmin,
    setSession,
    clearSession,
  }
})
