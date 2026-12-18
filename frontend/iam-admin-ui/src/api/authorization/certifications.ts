import http from '@/api/client/http'

export interface AccessCertificationCampaign {
  id: string
  tenantId: string
  campaignName: string
  description?: string | null
  status: 'OPEN' | 'CLOSED' | string
  dueAt?: string | null
  createdBy: string
  closedBy?: string | null
  closedAt?: string | null
  version: number
  createdAt: string
}

export interface AccessCertificationItem {
  id: string
  campaignId: string
  roleId: string
  permissionId: string
  resourceCode: string
  operationCode: string
  decision: 'PENDING' | 'KEEP' | 'REVOKE' | string
  reviewerId?: string | null
  reviewComment?: string | null
  reviewedAt?: string | null
  version: number
}

export async function listCertificationCampaigns(): Promise<AccessCertificationCampaign[]> {
  const { data } = await http.get<AccessCertificationCampaign[]>('/admin/v1/authorization/certifications')
  return data ?? []
}

export async function createCertificationCampaign(payload: {
  campaignName: string
  description?: string
  dueAt?: string
}): Promise<{ campaign: AccessCertificationCampaign; itemCount: number }> {
  const { data } = await http.post<{ campaign: AccessCertificationCampaign; itemCount: number }>(
    '/admin/v1/authorization/certifications',
    payload,
  )
  return data
}

export async function listCertificationItems(campaignId: string): Promise<AccessCertificationItem[]> {
  const { data } = await http.get<AccessCertificationItem[]>(
    `/admin/v1/authorization/certifications/${campaignId}/items`,
  )
  return data ?? []
}

export async function decideCertificationItem(
  campaignId: string,
  itemId: string,
  decision: 'KEEP' | 'REVOKE',
  comment?: string,
): Promise<AccessCertificationItem> {
  const { data } = await http.post<AccessCertificationItem>(
    `/admin/v1/authorization/certifications/${campaignId}/items/${itemId}/decide`,
    { decision, comment },
  )
  return data
}

export async function closeCertificationCampaign(
  campaignId: string,
): Promise<AccessCertificationCampaign> {
  const { data } = await http.post<AccessCertificationCampaign>(
    `/admin/v1/authorization/certifications/${campaignId}/close`,
  )
  return data
}
