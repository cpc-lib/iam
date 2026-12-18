/** 审计服务类型（与 backend/iam-audit-service AuditLogResponse & V2.0OLAP分析对应） */

/** 64 位 ID 统一以十进制字符串承载（SPEC 47 §9），避免超出 JS 安全整数精度 */
export type AuditId = string

/** GET /admin/v1/audit/logs 返回条目 */
export interface AuditLog {
  id: AuditId
  tenantId: AuditId
  actorId: AuditId
  action: string
  resourceType: string
  resourceId: AuditId
  detail: string | null
  /** 端到端链路 TraceId（spec §14.1）；MQ 归集的事件可能缺失 */
  traceId: string | null
  createdAt: string
}

/** GET /admin/v1/audit/logs 查询参数（tenantId 必填，其余可选） */
export interface AuditLogQueryParams {
  tenantId: AuditId
  actorId?: AuditId
  action?: string
  /** 端到端链路 TraceId（精确匹配，最长 64） */
  traceId?: string
  /** ISO-8601 即时时间 */
  from?: string
  to?: string
  limit?: number
}

// ---------- V2.0: ClickHouse / OLAP 审计聚合分析与冷归档导出 ----------

export interface AuditDistributionBucket {
  key: string
  count: number
}

export interface AuditAnalyticsSummary {
  tenantId: AuditId
  totalEvents: number
  allowCount: number
  denyCount: number
  highRiskEventCount: number
  olapEngine: 'CLICKHOUSE' | 'RELATIONAL_OLAP'
  actionDistribution: Record<string, number>
  resourceDistribution: Record<string, number>
  topActions?: AuditDistributionBucket[]
  topResources?: AuditDistributionBucket[]
}

export interface AuditArchiveExportResult {
  tenantId: AuditId
  exportedCount: number
  storageTarget: string
  exportedAt: string
}

// ---------- MQ 死信台账与人工重投（spec §14.2.4） ----------

export type DeadLetterStatus = 'PENDING' | 'REPLAYED' | 'DISCARDED'

/** GET /admin/v1/audit/dead-letters 返回条目（不含 payload / headers） */
export interface DeadLetterSummary {
  id: AuditId
  tenantId: AuditId | null
  queueName: string
  messageId: string
  originalQueue: string | null
  originalExchange: string | null
  routingKey: string | null
  eventType: string | null
  errorCode: string | null
  errorMessage: string | null
  status: DeadLetterStatus
  replayCount: number
  resolutionNote: string | null
  firstSeenAt: string
  lastSeenAt: string
  resolvedAt: string | null
  resolvedBy: AuditId | null
  version: number
}

/** GET /admin/v1/audit/dead-letters/{id} 详情（含原始消息体与可重投头） */
export interface DeadLetterDetail extends DeadLetterSummary {
  payload: string
  headersJson: string | null
}

export interface DeadLetterQueryParams {
  status?: DeadLetterStatus
  queueName?: string
  limit?: number
}

// ---------- 统一审计管线：防篡改哈希链与保留周期（spec §14.2.7） ----------

/** GET /admin/v1/audit/chain-verification 返回结果 */
export interface AuditChainVerificationResult {
  tenantId: AuditId
  verifiedCount: number
  /** 首个校验不通过的日志 ID；链路一致时为 null */
  firstBrokenLogId: AuditId | null
  consistent: boolean
}

/** GET /admin/v1/audit/retention-policy 返回结果 */
export interface AuditRetentionPolicy {
  tenantId: AuditId
  retentionDays: number
  updatedAt: string
}
