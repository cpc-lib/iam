import http from '@/api/client/http'
import type { CreatePositionRequest, PositionItem, UpdatePositionRequest } from '@/types/organization'
import { newIdempotencyKey } from '@/api/identity/idempotency'

interface RawPositionResponse {
  id: string
  tenantId?: string
  positionCode?: string
  code?: string
  positionName?: string
  name?: string
  organizationId?: string | null
  description?: string | null
  sortOrder?: number
  status: string
  version?: number
  createdAt?: string
  updatedAt?: string | null
}

function normalizePosition(raw: RawPositionResponse, fallbackTenantId = ''): PositionItem {
  return {
    id: String(raw.id),
    tenantId: raw.tenantId ? String(raw.tenantId) : fallbackTenantId,
    code: raw.positionCode ?? raw.code ?? '',
    name: raw.positionName ?? raw.name ?? '',
    organizationId: raw.organizationId != null ? String(raw.organizationId) : null,
    description: raw.description ?? null,
    sortOrder: raw.sortOrder ?? 0,
    status: raw.status,
    version: raw.version != null ? Number(raw.version) : 0,
    createdAt: raw.createdAt ?? '',
    updatedAt: raw.updatedAt ?? null,
  }
}

/** 查询岗位列表（GET /admin/v1/positions） */
export async function listPositions(tenantId: string, status?: string): Promise<PositionItem[]> {
  const { data } = await http.get<RawPositionResponse[]>('/admin/v1/positions', {
    params: { tenantId, status },
  })
  return (data ?? []).map((item) => normalizePosition(item, tenantId))
}

/** 创建岗位（POST /admin/v1/positions → 201） */
export async function createPosition(req: CreatePositionRequest): Promise<PositionItem> {
  const payload = {
    positionCode: req.code,
    positionName: req.name,
    organizationId: req.organizationId ?? null,
    description: req.description ?? null,
    sortOrder: req.sortOrder ?? 0,
  }
  const { data } = await http.post<RawPositionResponse>('/admin/v1/positions', payload, {
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return normalizePosition(data)
}

/** 查询岗位详情（GET /admin/v1/positions/{positionId}） */
export async function getPositionDetail(positionId: string, tenantId: string): Promise<PositionItem> {
  const { data } = await http.get<RawPositionResponse>(`/admin/v1/positions/${positionId}`, {
    params: { tenantId },
  })
  return normalizePosition(data, tenantId)
}

/** 更新岗位（PUT /admin/v1/positions/{positionId}） */
export async function updatePosition(
  positionId: string,
  req: UpdatePositionRequest,
): Promise<PositionItem> {
  const payload = {
    positionCode: req.code ?? '',
    positionName: req.name,
    organizationId: req.organizationId ?? null,
    description: req.description ?? null,
    sortOrder: req.sortOrder ?? 0,
    version: req.version ?? 0,
  }
  const { data } = await http.put<RawPositionResponse>(`/admin/v1/positions/${positionId}`, payload, {
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return normalizePosition(data)
}

/** 删除岗位（DELETE /admin/v1/positions/{positionId}） */
export async function deletePosition(positionId: string, tenantId: string, version = 0): Promise<void> {
  await http.delete(`/admin/v1/positions/${positionId}`, {
    params: { tenantId, version },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
}

/** 启用岗位（POST /admin/v1/positions/{positionId}/enable） */
export async function enablePosition(positionId: string, tenantId: string, version = 0): Promise<PositionItem> {
  const { data } = await http.post<RawPositionResponse>(
    `/admin/v1/positions/${positionId}/enable`,
    { version },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return normalizePosition(data, tenantId)
}

/** 停用岗位（POST /admin/v1/positions/{positionId}/disable） */
export async function disablePosition(positionId: string, tenantId: string, version = 0): Promise<PositionItem> {
  const { data } = await http.post<RawPositionResponse>(
    `/admin/v1/positions/${positionId}/disable`,
    { version },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return normalizePosition(data, tenantId)
}
