import http from '@/api/client/http'

export interface GuestShareLinkItem {
  id: string
  tenantId: string
  resourceType: string
  resourceId: string
  resourceName?: string | null
  createdBy: string
  passcodeRequired: boolean
  maxAccessCount: number
  accessCount: number
  watermarkEnforced: boolean
  status: 'ACTIVE' | 'REVOKED' | 'EXPIRED' | 'EXHAUSTED' | string
  expiresAt: string
  revokedAt?: string | null
  createdAt: string
}

export interface CreateGuestShareLinkPayload {
  resourceType: string
  resourceId: string
  resourceName?: string
  passcode?: string
  maxAccessCount?: number
  watermarkEnforced?: boolean
  expiresAt?: string
}

export interface CreatedGuestShareLinkResponse {
  link: GuestShareLinkItem
  shareToken: string
}

export interface VerifiedGuestAccessResponse {
  linkId: string
  tenantId: string
  resourceType: string
  resourceId: string
  resourceName?: string | null
  watermarkEnforced: boolean
  remainingAccessCount: number
  expiresAt: string
}

export async function listGuestShareLinks(limit = 100): Promise<GuestShareLinkItem[]> {
  const { data } = await http.get<GuestShareLinkItem[]>('/api/v1/shares/guest-links', { params: { limit } })
  return data
}

export async function createGuestShareLink(
  payload: CreateGuestShareLinkPayload,
): Promise<CreatedGuestShareLinkResponse> {
  const { data } = await http.post<CreatedGuestShareLinkResponse>('/api/v1/shares/guest-links', payload)
  return data
}

export async function revokeGuestShareLink(linkId: string): Promise<{ linkId: string; revoked: boolean }> {
  const { data } = await http.post<{ linkId: string; revoked: boolean }>(
    `/api/v1/shares/guest-links/${linkId}/revoke`,
    {},
  )
  return data
}

export async function verifyGuestShareLink(payload: {
  token: string
  passcode?: string
}): Promise<VerifiedGuestAccessResponse> {
  const { data } = await http.post<VerifiedGuestAccessResponse>('/api/v1/public/guest-shares/verify', payload)
  return data
}
