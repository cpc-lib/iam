import http from '@/api/client/http'
import type {
  CreateDataScopeRequest,
  DataScopeListItem,
  EntityResponse,
  PermissionVersionResponse,
  ReplaceDataScopesRequest,
  UpdateDataScopeRequest,
} from '@/types/authorization'
import { idempotencyKey } from './idempotency'

/** 创建数据范围：POST /admin/v1/data-scopes → 201 EntityResponse */
export async function createDataScope(req: CreateDataScopeRequest): Promise<EntityResponse> {
  const { data } = await http.post<EntityResponse>('/admin/v1/data-scopes', req, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 查询当前租户数据范围列表（DEF-178）：GET /admin/v1/data-scopes */
export async function listDataScopes(): Promise<DataScopeListItem[]> {
  const { data } = await http.get<DataScopeListItem[]>('/admin/v1/data-scopes')
  return data
}

/** 更新数据范围（DEF-178）：PUT /admin/v1/data-scopes/{id} */
export async function updateDataScope(
  dataScopeId: string,
  req: UpdateDataScopeRequest,
): Promise<EntityResponse> {
  const { data } = await http.put<EntityResponse>(`/admin/v1/data-scopes/${dataScopeId}`, req, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 删除（停用）数据范围（DEF-178）：DELETE /admin/v1/data-scopes/{id} */
export async function deleteDataScope(dataScopeId: string): Promise<EntityResponse> {
  const { data } = await http.delete<EntityResponse>(`/admin/v1/data-scopes/${dataScopeId}`, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 整体替换角色权限上的数据范围绑定：PUT /admin/v1/role-permissions/{id}/data-scopes */
export async function replaceRolePermissionDataScopes(
  rolePermissionId: string,
  req: ReplaceDataScopesRequest,
): Promise<PermissionVersionResponse> {
  const { data } = await http.put<PermissionVersionResponse>(
    `/admin/v1/role-permissions/${rolePermissionId}/data-scopes`,
    req,
    { headers: { 'Idempotency-Key': idempotencyKey() } },
  )
  return data
}
