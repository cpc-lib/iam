import http from '@/api/client/http'
import type {
  CreateFieldPolicyRequest,
  EntityResponse,
  FieldPolicyListItem,
  PermissionVersionResponse,
  ReplaceFieldPoliciesRequest,
  UpdateFieldPolicyRequest,
} from '@/types/authorization'
import { idempotencyKey } from './idempotency'

/** 创建字段策略：POST /admin/v1/field-policies → 201 EntityResponse */
export async function createFieldPolicy(req: CreateFieldPolicyRequest): Promise<EntityResponse> {
  const { data } = await http.post<EntityResponse>('/admin/v1/field-policies', req, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 查询当前租户字段策略列表（DEF-178）：GET /admin/v1/field-policies */
export async function listFieldPolicies(): Promise<FieldPolicyListItem[]> {
  const { data } = await http.get<FieldPolicyListItem[]>('/admin/v1/field-policies')
  return data
}

/** 更新字段策略（DEF-178）：PUT /admin/v1/field-policies/{id} */
export async function updateFieldPolicy(
  fieldPolicyId: string,
  req: UpdateFieldPolicyRequest,
): Promise<EntityResponse> {
  const { data } = await http.put<EntityResponse>(`/admin/v1/field-policies/${fieldPolicyId}`, req, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 删除（停用）字段策略（DEF-178）：DELETE /admin/v1/field-policies/{id} */
export async function deleteFieldPolicy(fieldPolicyId: string): Promise<EntityResponse> {
  const { data } = await http.delete<EntityResponse>(`/admin/v1/field-policies/${fieldPolicyId}`, {
    headers: { 'Idempotency-Key': idempotencyKey() },
  })
  return data
}

/** 整体替换角色权限上的字段策略绑定：PUT /admin/v1/role-permissions/{id}/field-policies */
export async function replaceRolePermissionFieldPolicies(
  rolePermissionId: string,
  req: ReplaceFieldPoliciesRequest,
): Promise<PermissionVersionResponse> {
  const { data } = await http.put<PermissionVersionResponse>(
    `/admin/v1/role-permissions/${rolePermissionId}/field-policies`,
    req,
    { headers: { 'Idempotency-Key': idempotencyKey() } },
  )
  return data
}
