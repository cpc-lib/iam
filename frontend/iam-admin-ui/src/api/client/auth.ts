import http, {
  AUTH_LOGIN_DELIVERY_CONFIRM_URL,
  AUTH_PASSWORD_CHANGE_URL,
  refreshAccessToken,
} from './http'

import type { IdentityType } from '@/utils/identityType'
export { detectIdentityType, type IdentityType } from '@/utils/identityType'

export interface LoginParams {
  tenantCode: string
  identityType: IdentityType
  identity: string
  password: string
}

export interface LoginData {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
  sessionId: string
  userId: string
  tenantId: string
  passwordResetRequired?: boolean
}

export interface RefreshData {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
  sessionId: string
}

export interface ChangePasswordParams {
  currentPassword: string
  newPassword: string
}

/** 账号密码登录（envelope 已由拦截器解包，以下函数直接返回 data） */
export async function login(params: LoginParams): Promise<LoginData> {
  const { data } = await http.post<LoginData>('/api/v1/auth/login', params)
  return data
}

/** 使用登录响应设置的 HttpOnly refresh cookie 与新签发的 accessToken 确认会话已交付。 */
export async function confirmLoginDelivery(
  sessionId: string,
  tenantId: string,
  accessToken?: string,
  userId?: string,
): Promise<void> {
  const headers: Record<string, string> = {
    'X-Tenant-Id': tenantId,
    'Idempotency-Key': newIdempotencyKey(),
  }
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`
  }
  if (userId) {
    headers['X-User-Id'] = userId
  }
  // Allow brief propagation window for async Outbox -> Redis session projection right after login
  const maxAttempts = 6
  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    try {
      await http.post(
        AUTH_LOGIN_DELIVERY_CONFIRM_URL,
        { sessionId },
        { headers },
      )
      return
    } catch (error: unknown) {
      const status =
        typeof error === 'object' && error !== null && 'status' in error
          ? (error as { status?: number }).status
          : undefined
      if (status !== 401 || attempt === maxAttempts) {
        throw error
      }
      await new Promise((resolve) => setTimeout(resolve, 400))
    }
  }
}

/** 使用 HttpOnly refresh cookie 换取新的 accessToken（与 401 拦截器共享单飞刷新协调器，防止 RFC 9700 令牌复用误杀会话） */
export async function refresh(): Promise<RefreshData> {
  const data = await refreshAccessToken()
  return {
    accessToken: data.accessToken,
    tokenType: data.tokenType ?? 'Bearer',
    expiresIn: data.expiresIn ?? 900,
    sessionId: data.sessionId ?? '',
  }
}

/** 重新认证后修改密码；服务端保留当前会话并撤销其他会话。 */
export async function changePassword(params: ChangePasswordParams): Promise<void> {
  await http.post(
    AUTH_PASSWORD_CHANGE_URL,
    {
      currentPassword: params.currentPassword.normalize('NFC'),
      newPassword: params.newPassword.normalize('NFC'),
    },
    {
      headers: {
        'Idempotency-Key': newIdempotencyKey(),
      },
    },
  )
}

/** 吊销当前会话（服务端清除 refresh cookie） */
export async function logout(sessionId?: string): Promise<void> {
  const headers: Record<string, string> = {
    'Idempotency-Key': newIdempotencyKey(),
  }
  if (sessionId) {
    headers['X-Session-Id'] = sessionId
  }
  await http.post('/api/v1/auth/logout', undefined, { headers })
}

function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `idem-${Date.now()}-${Math.random().toString(36).slice(2)}${Math.random()
    .toString(36)
    .slice(2)}`
}
