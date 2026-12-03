import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { deferred } from './deferred'
import { apiGet, apiPost, getCsrfToken, http, registerHttpHandlers, setCsrfToken } from '../src/api/http'

const adapter = http.defaults.adapter
const onAuthExpired = vi.fn()

beforeEach(() => {
  onAuthExpired.mockClear()
  registerHttpHandlers({ onAuthExpired })
  http.defaults.adapter = async config => Promise.reject({
    config,
    response: { status: 403, data: { code: 1005, msg: '账号已停用' } },
  })
})

afterEach(() => {
  registerHttpHandlers({})
  setCsrfToken('')
  http.defaults.adapter = adapter
})

describe('requests across a session change', () => {
  it('ignores the CSRF header on a response from the previous session', async () => {
    const started = deferred()
    const finish = deferred()
    http.defaults.adapter = async config => {
      started.resolve()
      await finish.promise
      return { config, status: 200, statusText: 'OK', headers: { 'x-csrf-token': 'previous' }, data: { code: 0 } }
    }
    const request = apiGet('/auth/session')
    await started.promise
    setCsrfToken('current')
    finish.resolve()
    await request
    expect(getCsrfToken()).toBe('current')
  })

  it.each([200, 401])('keeps the new login when an old expiry arrives with HTTP %i', async status => {
    const started = deferred()
    const finish = deferred()
    http.defaults.adapter = async config => {
      started.resolve()
      await finish.promise
      const response = { config, status, statusText: '', headers: {}, data: { code: 1002, msg: '会话已过期' } }
      if (status === 401) throw { config, response }
      return response
    }
    const request = apiGet('/auth/session')
    await started.promise
    setCsrfToken('current')
    finish.resolve()
    await expect(request).rejects.toMatchObject({ code: 1002 })
    expect(onAuthExpired).not.toHaveBeenCalled()
  })
})

describe('disabled account responses', () => {
  it('expires an active session when a private request reports code 1005', async () => {
    await expect(apiGet('/admin/auth/pending')).rejects.toMatchObject({ code: 1005 })
    expect(onAuthExpired).toHaveBeenCalledExactlyOnceWith(1005, '账号已停用')
  })

  it('keeps a failed login for a disabled account local to its login form', async () => {
    await expect(apiPost('/login', {})).rejects.toMatchObject({ code: 1005 })
    expect(onAuthExpired).not.toHaveBeenCalled()
  })
})
