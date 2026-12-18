import http from '@/api/client/http'

export interface TotpStatus {
  enabled: boolean
  status: 'NOT_ENROLLED' | 'PENDING' | 'ACTIVE' | 'DISABLED' | string
  enrolledAt?: string | null
  verifiedAt?: string | null
}

export interface TotpEnrollment {
  secretBase32: string
  otpauthUri: string
  issuer: string
  periodSeconds: number
}

export interface ServiceApiKeyItem {
  id: string
  tenantId: string
  keyName: string
  keyPrefix: string
  scopesJson?: string | null
  status: 'ACTIVE' | 'REVOKED' | string
  expiresAt?: string | null
  lastUsedAt?: string | null
  createdBy: string
  revokedBy?: string | null
  revokedAt?: string | null
  version: number
  createdAt: string
}

export interface CreatedServiceApiKey {
  apiKey: ServiceApiKeyItem
  plaintextKey: string
}

export async function getTotpStatus(): Promise<TotpStatus> {
  const { data } = await http.get<TotpStatus>('/api/v1/auth/mfa/totp/status')
  return data
}

export async function enrollTotp(accountLabel?: string): Promise<TotpEnrollment> {
  const { data } = await http.post<TotpEnrollment>('/api/v1/auth/mfa/totp/enroll', {
    accountLabel,
  })
  return data
}

export async function verifyAndEnableTotp(code: string): Promise<TotpStatus> {
  const { data } = await http.post<TotpStatus>('/api/v1/auth/mfa/totp/verify-enable', { code })
  return data
}

export async function disableTotp(code: string): Promise<TotpStatus> {
  const { data } = await http.post<TotpStatus>('/api/v1/auth/mfa/totp/disable', { code })
  return data
}

export async function listServiceApiKeys(): Promise<ServiceApiKeyItem[]> {
  const { data } = await http.get<ServiceApiKeyItem[]>('/admin/v1/auth/api-keys')
  return data ?? []
}

export async function createServiceApiKey(payload: {
  keyName: string
  scopes?: string[]
  expiresAt?: string
}): Promise<CreatedServiceApiKey> {
  const { data } = await http.post<CreatedServiceApiKey>('/admin/v1/auth/api-keys', payload)
  return data
}

export async function revokeServiceApiKey(keyId: string): Promise<ServiceApiKeyItem> {
  const { data } = await http.post<ServiceApiKeyItem>(`/admin/v1/auth/api-keys/${keyId}/revoke`)
  return data
}
