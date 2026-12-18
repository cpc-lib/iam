import http from '@/api/client/http'
import type {
  CreateOrganizationRequest,
  DepartmentMember,
  DepartmentNode,
  EntityCreated,
  OrganizationDetail,
  UpdateOrganizationRequest,
} from '@/types/organization'
import { newIdempotencyKey } from '@/api/identity/idempotency'

interface RawEntityCreated {
  id?: string
  organizationId?: string | number
  version: number
  status: string
}

interface RawDepartmentNode {
  id: string
  tenantId?: string
  parentId?: string | null
  leaderUserId?: string | null
  orgCode?: string
  code?: string
  orgName?: string
  name?: string
  sortOrder?: number
  depth?: number
  status: string
  version?: number
  createdAt?: string
  updatedAt?: string | null
  children?: RawDepartmentNode[]
}

interface RawDepartmentMember {
  assignmentId?: string | null
  userId: string
  username: string
  displayName?: string | null
  realName?: string | null
  email?: string | null
  phone?: string | null
  positionId?: string | null
  positionName?: string | null
  assignmentType?: string | null
  isPrimary?: boolean
  effectiveFrom?: string | null
  effectiveTo?: string | null
  status: string
}

function toEntityCreated(raw: RawEntityCreated): EntityCreated {
  return {
    id: raw.id ?? String(raw.organizationId),
    version: Number(raw.version ?? 0),
    status: raw.status,
  }
}

function normalizeNode(raw: RawDepartmentNode, fallbackTenantId: string): DepartmentNode {
  return {
    id: String(raw.id),
    tenantId: raw.tenantId ? String(raw.tenantId) : fallbackTenantId,
    parentId: raw.parentId != null ? String(raw.parentId) : null,
    leaderUserId: raw.leaderUserId != null ? String(raw.leaderUserId) : null,
    code: raw.orgCode ?? raw.code ?? '',
    name: raw.orgName ?? raw.name ?? '',
    sortOrder: raw.sortOrder ?? 0,
    status: raw.status,
    version: raw.version != null ? Number(raw.version) : 0,
    children: (raw.children ?? []).map((child) => normalizeNode(child, fallbackTenantId)),
  }
}

function normalizeMember(raw: RawDepartmentMember): DepartmentMember {
  const assignmentType = raw.assignmentType ?? (raw.isPrimary === false ? 'SECONDARY' : 'PRIMARY')
  return {
    assignmentId: raw.assignmentId != null ? String(raw.assignmentId) : null,
    userId: String(raw.userId),
    username: raw.username,
    realName: raw.displayName ?? raw.realName ?? null,
    email: raw.email ?? null,
    phone: raw.phone ?? null,
    positionId: raw.positionId != null ? String(raw.positionId) : null,
    positionName: raw.positionName ?? null,
    assignmentType,
    isPrimary: raw.isPrimary ?? assignmentType === 'PRIMARY',
    effectiveFrom: raw.effectiveFrom ?? null,
    effectiveTo: raw.effectiveTo ?? null,
    status: raw.status,
  }
}

/** 创建组织节点（POST /admin/v1/organizations → 201） */
export async function createOrganization(req: CreateOrganizationRequest): Promise<EntityCreated> {
  const { data } = await http.post<RawEntityCreated>('/admin/v1/organizations', req, {
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return toEntityCreated(data)
}

/** 获取组织架构树（GET /admin/v1/organizations/tree） */
export async function getOrganizationTree(tenantId: string): Promise<DepartmentNode[]> {
  const { data } = await http.get<RawDepartmentNode[]>('/admin/v1/organizations/tree', {
    params: { tenantId },
  })
  return (data ?? []).map((node) => normalizeNode(node, tenantId))
}

/** 获取部门树（GET /admin/v1/departments） */
export async function getDepartmentTree(tenantId: string): Promise<DepartmentNode[]> {
  const { data } = await http.get<RawDepartmentNode[]>('/admin/v1/departments', {
    params: { tenantId },
  })
  return (data ?? []).map((node) => normalizeNode(node, tenantId))
}

/** 获取组织/部门详情（GET /admin/v1/organizations/{organizationId}） */
export async function getOrganizationDetail(organizationId: string, tenantId: string): Promise<OrganizationDetail> {
  const { data } = await http.get<RawDepartmentNode>(`/admin/v1/organizations/${organizationId}`, {
    params: { tenantId },
  })
  return {
    id: String(data.id),
    tenantId: data.tenantId ? String(data.tenantId) : tenantId,
    parentId: data.parentId != null ? String(data.parentId) : null,
    code: data.orgCode ?? data.code ?? '',
    name: data.orgName ?? data.name ?? '',
    sortOrder: data.sortOrder ?? 0,
    status: data.status,
    createdAt: data.createdAt ?? '',
    updatedAt: data.updatedAt ?? null,
  }
}

/** 更新组织/部门信息（PUT /admin/v1/organizations/{organizationId}） */
export async function updateOrganization(
  organizationId: string,
  req: UpdateOrganizationRequest,
): Promise<EntityCreated> {
  const payload = {
    orgCode: req.orgCode ?? '',
    orgName: req.orgName ?? req.name,
    parentId: req.parentId ?? null,
    leaderUserId: req.leaderUserId ?? null,
    version: req.version ?? 0,
  }
  const { data } = await http.put<RawEntityCreated>(`/admin/v1/organizations/${organizationId}`, payload, {
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return toEntityCreated(data)
}

/** 删除组织节点（DELETE /admin/v1/organizations/{organizationId}） */
export async function deleteOrganization(
  organizationId: string,
  tenantId: string,
  version = 0,
): Promise<void> {
  await http.delete(`/admin/v1/organizations/${organizationId}`, {
    params: { tenantId, version },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
}

/** 停用组织节点（POST /admin/v1/organizations/{organizationId}/disable） */
export async function disableOrganization(
  organizationId: string,
  tenantId: string,
  version = 0,
): Promise<EntityCreated> {
  const { data } = await http.post<RawEntityCreated>(
    `/admin/v1/organizations/${organizationId}/disable`,
    { version },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return toEntityCreated(data)
}

/** 启用组织节点（POST /admin/v1/organizations/{organizationId}/enable） */
export async function enableOrganization(
  organizationId: string,
  tenantId: string,
  version = 0,
): Promise<EntityCreated> {
  const { data } = await http.post<RawEntityCreated>(
    `/admin/v1/organizations/${organizationId}/enable`,
    { version },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return toEntityCreated(data)
}

/** 查询部门成员（GET /admin/v1/organizations/{organizationId}/members） */
export async function listOrganizationMembers(
  organizationId: string,
  tenantId: string,
  includeSecondary = true,
): Promise<DepartmentMember[]> {
  const { data } = await http.get<RawDepartmentMember[]>(`/admin/v1/organizations/${organizationId}/members`, {
    params: { tenantId, includeSecondary },
  })
  return (data ?? []).map(normalizeMember)
}
