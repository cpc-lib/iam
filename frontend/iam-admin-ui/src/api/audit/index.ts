import http from '@/api/client/http'
import type {
  AuditAnalyticsSummary,
  AuditArchiveExportResult,
  AuditLog,
  AuditLogQueryParams,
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
