import http from '@/api/client/http'
import type { TenantBootstrapRequest, TenantBootstrapResponse } from '@/types/identity'
import { newIdempotencyKey } from './idempotency'

export type BootstrapTenantParams = TenantBootstrapRequest

export interface BootstrapTenantOptions {
  bootstrapToken: string
}

/**
 * 引导租户与初始管理员（POST /admin/v1/tenants/bootstrap → 202 Accepted）。
 * 必须携带 X-IAM-Bootstrap-Token 请求头（DEF-054 / DEF-061）。
 */
export async function bootstrapTenant(
  params: BootstrapTenantParams,
  options: BootstrapTenantOptions,
): Promise<TenantBootstrapResponse> {
  const { data } = await http.post<TenantBootstrapResponse>(
    '/admin/v1/tenants/bootstrap',
    params,
    {
      headers: {
        'Idempotency-Key': newIdempotencyKey(),
        'X-IAM-Bootstrap-Token': options.bootstrapToken,
      },
    },
  )
  return data
}
