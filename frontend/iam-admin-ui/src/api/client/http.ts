import axios from 'axios'
import type { AxiosError, InternalAxiosRequestConfig } from 'axios'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from './errors'
import type { ApiResponse } from '@/types/api'

export const AUTH_REFRESH_URL = '/api/v1/auth/refresh'
export const AUTH_LOGIN_DELIVERY_CONFIRM_URL = '/api/v1/auth/login-deliveries/confirm'
export const AUTH_PASSWORD_CHANGE_URL = '/api/v1/auth/password/change'

/** 认证凭据命令不做 401 静默重试，避免循环或重复提交敏感凭据。 */
const NO_RETRY_URLS = [
  '/api/v1/auth/login',
  AUTH_LOGIN_DELIVERY_CONFIRM_URL,
  AUTH_PASSWORD_CHANGE_URL,
  AUTH_REFRESH_URL,
]

/** 公开认证入口豁免自动附加 Idempotency-Key（D-4）。 */
const NO_IDEMPOTENCY_URLS = [
  '/api/v1/auth/login',
  AUTH_REFRESH_URL,
  '/api/v1/auth/webauthn/login/',
  '/admin/v1/tenants/bootstrap',
]

const WRITE_HTTP_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

type RetryableRequestConfig = InternalAxiosRequestConfig & { _retry?: boolean }

const http = axios.create({
  baseURL: '/',
  timeout: 15000,
  withCredentials: true,
})

function randomHex(byteLength: number): string {
  const bytes = new Uint8Array(byteLength)
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    crypto.getRandomValues(bytes)
  } else {
    for (let i = 0; i < byteLength; i++) {
      bytes[i] = Math.floor(Math.random() * 256)
    }
  }
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
}

function newRequestId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `req-${Date.now()}-${Math.random().toString(36).slice(2)}`
}

// 请求拦截：附加 Authorization / X-Tenant-Id / X-User-Id / X-Request-Id / X-Trace-Id / W3C traceparent
http.interceptors.request.use((config) => {
  const { accessToken, user } = useAuthStore.getState()
  if (accessToken && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${accessToken}`
  }
  if (user?.tenantId && !config.headers['X-Tenant-Id']) {
    config.headers['X-Tenant-Id'] = user.tenantId
  }
  if (user?.userId && !config.headers['X-User-Id']) {
    config.headers['X-User-Id'] = user.userId
  }
  const traceId = randomHex(16)
  const spanId = randomHex(8)
  const requestId = newRequestId()
  config.headers['X-Request-Id'] = requestId
  config.headers['X-Trace-Id'] = traceId
  config.headers.traceparent = `00-${traceId}-${spanId}-01`
  const method = (config.method ?? 'GET').toUpperCase()
  const url = config.url ?? ''
  if (
    WRITE_HTTP_METHODS.has(method) &&
    !NO_IDEMPOTENCY_URLS.some((prefix) => url.includes(prefix)) &&
    !config.headers.get?.('Idempotency-Key') &&
    !config.headers['Idempotency-Key']
  ) {
    config.headers['Idempotency-Key'] = requestId
  }
  return config
})

// 响应拦截：解包统一 envelope { success, code, message?, data?, traceId }（null 成员由后端省略）
http.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse<unknown> | undefined
    if (body && typeof body === 'object' && 'success' in body) {
      if (!body.success) {
        throw ApiError.fromEnvelope(body, response.status)
      }
      response.data = body.data ?? null
    }
    return response
  },
  async (error: AxiosError) => {
    const config = error.config as RetryableRequestConfig | undefined
    const status = error.response?.status
    const body = error.response?.data as Partial<ApiResponse<unknown>> | undefined

    const canRetry =
      status === 401 &&
      !!config &&
      !config._retry &&
      typeof config.url === 'string' &&
      !NO_RETRY_URLS.some((url) => config.url?.includes(url)) &&
      typeof body?.code === 'string' &&
      body.code.startsWith('IAM_AUTH')

    if (canRetry && config) {
      config._retry = true
      try {
        // DEF-127: If another concurrent request already rotated accessToken, retry directly with the newer token
        // instead of issuing a redundant refresh that exhausts Gateway rate limits.
        const currentToken = useAuthStore.getState().accessToken
        const sentAuth =
          typeof config.headers?.Authorization === 'string' ? config.headers.Authorization : undefined
        if (currentToken && sentAuth && sentAuth !== `Bearer ${currentToken}`) {
          config.headers.Authorization = `Bearer ${currentToken}`
          return http.request(config)
        }
        const refreshed = await refreshAccessToken()
        useAuthStore.getState().setAccessToken(refreshed.accessToken, refreshed.sessionId)
        config.headers.Authorization = `Bearer ${refreshed.accessToken}`
        return http.request(config)
      } catch {
        // 刷新失败：清空本地会话并回到登录页
        handleSessionExpired()
      }
    } else if (
      status === 401 &&
      config?._retry &&
      typeof body?.code === 'string' &&
      body.code.startsWith('IAM_AUTH')
    ) {
      handleSessionExpired()
    }
    throw ApiError.fromAxiosError(error)
  },
)

export interface SilentRefreshPayload {
  accessToken: string
  tokenType?: 'Bearer'
  expiresIn?: number
  sessionId?: string
}

let refreshPromise: Promise<SilentRefreshPayload> | null = null

/** 静默刷新（HttpOnly refresh cookie），全应用共享单飞 Promise 并强制 15s 超时（DEF-127） */
export function refreshAccessToken(): Promise<SilentRefreshPayload> {
  refreshPromise ??= axios
    .post<ApiResponse<SilentRefreshPayload>>(AUTH_REFRESH_URL, undefined, {
      withCredentials: true,
      timeout: 15_000,
    })
    .then((res) => {
      const body = res.data
      if (!body?.success || !body.data?.accessToken) {
        throw new ApiError(body?.code ?? 'IAM_AUTH_REFRESH_FAILED', '会话刷新失败，请重新登录')
      }
      return {
        accessToken: body.data.accessToken,
        tokenType: body.data.tokenType,
        expiresIn: body.data.expiresIn,
        sessionId: body.data.sessionId,
      }
    })
    .finally(() => {
      refreshPromise = null
    })
  return refreshPromise
}

function handleSessionExpired(): void {
  useAuthStore.getState().clearAuth()
  if (!window.location.pathname.startsWith('/login')) {
    window.location.href = '/login'
  }
}

export default http
