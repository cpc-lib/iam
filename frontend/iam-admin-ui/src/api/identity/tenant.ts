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
 * DEF-180 起仅供无人值守 CLI/CI 冷启动；管理端一律改用 {@link createTenant}。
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

/**
 * 管理端创建租户（POST /admin/v1/tenants → 202 Accepted，DEF-180）。
 * 走正常平台鉴权：网关委托上下文 + 平台管理员角色 + `tenant:create` PEP 校验，
 * 浏览器表单不再携带基础设施引导令牌。
 */
export async function createTenant(
  params: BootstrapTenantParams,
): Promise<TenantBootstrapResponse> {
  const { data } = await http.post<TenantBootstrapResponse>('/admin/v1/tenants', params, {
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return data
}
