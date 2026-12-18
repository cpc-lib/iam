import http from '@/api/client/http'
import type {
  AuditAnalyticsSummary,
  AuditArchiveExportResult,
  AuditChainVerificationResult,
  AuditLog,
  AuditLogQueryParams,
  AuditRetentionPolicy,
  DeadLetterDetail,
  DeadLetterQueryParams,
  DeadLetterSummary,
} from '@/types/audit'

/**
 * 审计日志查询 —— AuditLogController#query（GET /admin/v1/audit/logs）。
 */
export async function queryAuditLogs(params: AuditLogQueryParams): Promise<AuditLog[]> {
  const { data } = await http.get<AuditLog[]>('/admin/v1/audit/logs', { params })
  return data
}

/**
 * V2.0 OLAP 审计聚合分析摘要（GET /api/v1/audit/analytics/summary）
 */
export async function fetchAuditAnalyticsSummary(tenantId: string): Promise<AuditAnalyticsSummary> {
  const { data } = await http.get<AuditAnalyticsSummary>('/api/v1/audit/analytics/summary', {
    params: { tenantId },
  })
  return data
}

/**
 * V2.0 审计冷归档批量导出（POST /api/v1/audit/archive-export）
 */
export async function exportAuditArchive(
  tenantId: string,
  options?: { from?: string; to?: string },
): Promise<AuditArchiveExportResult> {
  const params: Record<string, string> = { tenantId }
  if (options?.from) params.from = options.from
  if (options?.to) params.to = options.to
  const { data } = await http.post<AuditArchiveExportResult>(
    '/api/v1/audit/archive-export',
    null,
    { params },
  )
  return data
}

// ---------- MQ 死信台账与人工介入（spec §14.2.4） ----------

/**
 * 死信台账分页查询 —— DeadLetterController#list（GET /admin/v1/audit/dead-letters）。
 * 租户与操作人由请求拦截器统一注入 X-Tenant-Id / X-User-Id，服务端以可信委托上下文裁决。
 */
export async function queryDeadLetters(params: DeadLetterQueryParams): Promise<DeadLetterSummary[]> {
  const { data } = await http.get<DeadLetterSummary[]>('/admin/v1/audit/dead-letters', { params })
  return data
}

/** 死信详情（含原始消息体与可重投消息头）。 */
export async function fetchDeadLetterDetail(deadLetterId: string): Promise<DeadLetterDetail> {
  const { data } = await http.get<DeadLetterDetail>(
    `/admin/v1/audit/dead-letters/${encodeURIComponent(deadLetterId)}`,
  )
  return data
}

/** 人工重投：按原始 exchange/routing key 重新投递到业务队列。 */
export async function replayDeadLetter(
  deadLetterId: string,
  note?: string,
): Promise<DeadLetterSummary> {
  const { data } = await http.post<DeadLetterSummary>(
    `/admin/v1/audit/dead-letters/${encodeURIComponent(deadLetterId)}/replay`,
    note ? { note } : {},
  )
  return data
}

/** 人工丢弃：终止该死信，不再重投，保留处置留痕。 */
export async function discardDeadLetter(
  deadLetterId: string,
  note?: string,
): Promise<DeadLetterSummary> {
  const { data } = await http.post<DeadLetterSummary>(
    `/admin/v1/audit/dead-letters/${encodeURIComponent(deadLetterId)}/discard`,
    note ? { note } : {},
  )
  return data
}

// ---------- 平台作用域死信（tenant=0，DEF-163 / DEF-180） ----------

/**
 * 平台作用域死信查询 —— DeadLetterController#listPlatform
 * （GET /admin/v1/audit/platform-dead-letters，mq-dead-letter:platform-read）。
 */
export async function queryPlatformDeadLetters(
  params: DeadLetterQueryParams,
): Promise<DeadLetterSummary[]> {
  const { data } = await http.get<DeadLetterSummary[]>(
    '/admin/v1/audit/platform-dead-letters',
    { params },
  )
  return data
}

/** 平台作用域死信详情（mq-dead-letter:platform-read）。 */
export async function fetchPlatformDeadLetterDetail(
  deadLetterId: string,
): Promise<DeadLetterDetail> {
  const { data } = await http.get<DeadLetterDetail>(
    `/admin/v1/audit/platform-dead-letters/${encodeURIComponent(deadLetterId)}`,
  )
  return data
}

/** 平台作用域死信重投（mq-dead-letter:platform-replay）。 */
export async function replayPlatformDeadLetter(
  deadLetterId: string,
  note?: string,
): Promise<DeadLetterSummary> {
  const { data } = await http.post<DeadLetterSummary>(
    `/admin/v1/audit/platform-dead-letters/${encodeURIComponent(deadLetterId)}/replay`,
    note ? { note } : {},
  )
  return data
}

/** 平台作用域死信丢弃（mq-dead-letter:platform-discard）。 */
export async function discardPlatformDeadLetter(
  deadLetterId: string,
  note?: string,
): Promise<DeadLetterSummary> {
  const { data } = await http.post<DeadLetterSummary>(
    `/admin/v1/audit/platform-dead-letters/${encodeURIComponent(deadLetterId)}/discard`,
    note ? { note } : {},
  )
  return data
}

// ---------- 统一审计管线：防篡改哈希链与保留周期（spec §14.2.7） ----------

/**
 * 按租户重算审计哈希链 —— AuditChainVerificationController#verify
 * （GET /admin/v1/audit/chain-verification，audit:verify）。
 * 保留期清理删除的历史行不参与校验，窗口首行以其 prev_digest 作为既定前缀。
 */
export async function verifyAuditChain(
  tenantId: string,
  options?: { afterId?: string; limit?: number },
): Promise<AuditChainVerificationResult> {
  const params: Record<string, string | number> = { tenantId }
  if (options?.afterId) params.afterId = options.afterId
  if (options?.limit) params.limit = options.limit
  const { data } = await http.get<AuditChainVerificationResult>(
    '/admin/v1/audit/chain-verification',
    { params },
  )
  return data
}

/**
 * 查询本租户审计保留策略（GET /admin/v1/audit/retention-policy，audit:retention-read）。
 * 未配置策略时服务端返回 404 IAM_AUDIT_RETENTION_NOT_FOUND（默认无限保留、永不清理）。
 */
export async function fetchAuditRetentionPolicy(
  tenantId: string,
): Promise<AuditRetentionPolicy> {
  const { data } = await http.get<AuditRetentionPolicy>('/admin/v1/audit/retention-policy', {
    params: { tenantId },
  })
  return data
}

/**
 * 调整本租户审计保留天数（PUT /admin/v1/audit/retention-policy，audit:retention-update）。
 * 租户与操作人由服务端可信委托上下文裁决。
 */
export async function updateAuditRetentionPolicy(
  retentionDays: number,
): Promise<AuditRetentionPolicy> {
  const { data } = await http.put<AuditRetentionPolicy>('/admin/v1/audit/retention-policy', {
    retentionDays,
  })
  return data
}
