import axios, { type AxiosRequestConfig } from 'axios'

export interface ApiResult<T = unknown> {
  code: number
  msg: string
  data: T
}

export class ApiError extends Error {
  code: number
  httpStatus?: number

  constructor(code: number, msg: string, httpStatus?: number) {
    super(msg)
    this.name = 'ApiError'
    this.code = code
    this.httpStatus = httpStatus
  }
}

let csrfToken = ''
let sessionVersion = 0
const requestVersions = new WeakMap<AxiosRequestConfig, number>()

export function setCsrfToken(token: string) {
  if (token !== csrfToken) {
    csrfToken = token
    sessionVersion++
  }
}

export function getCsrfToken(): string {
  return csrfToken
}

type ErrorHandler = (code: number, msg: string) => void
let onAuthExpired: ErrorHandler | null = null
let onToastError: ErrorHandler | null = null

export function registerHttpHandlers(handlers: {
  onAuthExpired?: ErrorHandler
  onToastError?: ErrorHandler
}) {
  onAuthExpired = handlers.onAuthExpired ?? null
  onToastError = handlers.onToastError ?? null
}

function reportApiError(code: number, message: string, url?: string) {
  const sessionEnded = code === 1002 || (code === 1005 && url !== '/login')
  if (sessionEnded && onAuthExpired) {
    onAuthExpired(code, message)
  } else {
    onToastError?.(code, message)
  }
}

export const http = axios.create({
  baseURL: '/api',
  timeout: 15000,
  withCredentials: true,
})

http.interceptors.request.use((config) => {
  requestVersions.set(config, sessionVersion)
  const method = (config.method || 'get').toUpperCase()
  if (['POST', 'PUT', 'DELETE', 'PATCH'].includes(method) && csrfToken) {
    config.headers = config.headers || {}
    config.headers['X-CSRF-TOKEN'] = csrfToken
  }
  return config
})

http.interceptors.response.use(
  (resp) => {
    const current = requestVersions.get(resp.config) === sessionVersion
    const headerToken = resp.headers?.['x-csrf-token']
    if (current && typeof headerToken === 'string' && headerToken) {
      setCsrfToken(headerToken)
    }
    const payload = resp.data as ApiResult | undefined
    if (payload && typeof payload.code === 'number' && payload.code !== 0) {
      if (current) reportApiError(payload.code, payload.msg, resp.config.url)
      return Promise.reject(new ApiError(payload.code, payload.msg, resp.status))
    }
    return resp
  },
  (err) => {
    const status = err?.response?.status
    const payload = err?.response?.data as ApiResult | undefined
    const code = payload?.code ?? (status === 401 ? 1002 : status === 403 ? 1003 : 3001)
    const msg = payload?.msg ?? err?.message ?? '网络或系统繁忙，请稍后重试'
    const config = err?.config ?? err?.response?.config
    if (!config || requestVersions.get(config) === sessionVersion) {
      reportApiError(code, msg, config?.url)
    }
    return Promise.reject(new ApiError(code, msg, status))
  },
)

export async function apiGet<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  const resp = await http.get<ApiResult<T>>(url, config)
  return resp.data.data
}

export async function apiPost<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  const resp = await http.post<ApiResult<T>>(url, data, config)
  return resp.data.data
}
