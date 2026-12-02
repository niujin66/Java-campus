import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiGet, apiPost, http, registerHttpHandlers } from '../src/api/http'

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
  http.defaults.adapter = adapter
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
