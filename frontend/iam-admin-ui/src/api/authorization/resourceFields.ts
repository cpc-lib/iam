import http from '@/api/client/http'
import type {
  EntityResponse,
  ReplaceResourceFieldsRequest,
  ResourceFieldListItem,
} from '@/types/authorization'
import { idempotencyKey } from './idempotency'

/** 整体替换资源字段元数据：PUT /admin/v1/resources/{resourceId}/fields → 200 EntityResponse */
export async function replaceResourceFields(
  resourceId: string,
  req: ReplaceResourceFieldsRequest,
): Promise<EntityResponse> {
  const { data } = await http.put<EntityResponse>(
    `/admin/v1/resources/${resourceId}/fields`,
    req,
    { headers: { 'Idempotency-Key': idempotencyKey() } },
  )
  return data
}

/** 查询资源已声明字段列表（DEF-178）：GET /admin/v1/resources/{resourceId}/fields */
export async function listResourceFields(resourceId: string): Promise<ResourceFieldListItem[]> {
  const { data } = await http.get<ResourceFieldListItem[]>(
    `/admin/v1/resources/${resourceId}/fields`,
  )
  return data
}
