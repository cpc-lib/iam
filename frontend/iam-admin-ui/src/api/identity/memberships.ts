import http from '@/api/client/http'

export interface UserTenantMembershipItem {
  id: string
  personId: string
  tenantId: string
  userId: string
  membershipRole: string
  status: string
  isDefault: boolean
  createdAt: string
}

export interface OffboardingHandoverTaskItem {
  id: string
  tenantId: string
  departingUserId: string
  successorUserId?: string | null
  handoverDomain: 'ORG_LEADER' | 'PENDING_APPROVALS' | 'ACTIVE_SHARES' | 'OWNED_FILES' | string
  status: 'PENDING' | 'COMPLETED' | 'WAIVED' | string
  notes?: string | null
  completedAt?: string | null
  createdAt: string
}

export async function listMyTenantMemberships(): Promise<UserTenantMembershipItem[]> {
  const { data } = await http.get<UserTenantMembershipItem[]>('/api/v1/memberships/me')
  return data
}

export async function linkUserToGlobalPerson(
  userId: string,
  payload: {
    fullName: string
    primaryEmail?: string
    primaryPhone?: string
    membershipRole?: string
    isDefault?: boolean
  },
): Promise<UserTenantMembershipItem> {
  const { data } = await http.post<UserTenantMembershipItem>(
    `/admin/v1/users/${userId}/global-membership`,
    payload,
  )
  return data
}

export async function initiateOffboardingHandover(
  userId: string,
  payload?: { successorUserId?: string; notes?: string },
): Promise<OffboardingHandoverTaskItem[]> {
  const { data } = await http.post<OffboardingHandoverTaskItem[]>(
    `/admin/v1/users/${userId}/offboarding-handover`,
    payload ?? {},
  )
  return data
}

export async function listOffboardingHandover(userId: string): Promise<OffboardingHandoverTaskItem[]> {
  const { data } = await http.get<OffboardingHandoverTaskItem[]>(
    `/admin/v1/users/${userId}/offboarding-handover`,
  )
  return data
}

export async function resolveOffboardingHandoverTask(
  taskId: string,
  payload: { status: 'COMPLETED' | 'WAIVED'; notes?: string },
): Promise<{ taskId: string; resolved: boolean }> {
  const { data } = await http.post<{ taskId: string; resolved: boolean }>(
    `/admin/v1/offboarding-handover/${taskId}/resolve`,
    payload,
  )
  return data
}
