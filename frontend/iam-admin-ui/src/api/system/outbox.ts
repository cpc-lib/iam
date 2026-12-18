import http from '@/api/client/http'

/** DEAD 状态的 Outbox 事件（列表视图，不含 payload）。 */
export interface DeadOutboxEvent {
  id: string
  eventId: string
  tenantId: string
  aggregateId: string
  aggregateVersion: number
  schemaVersion: number
  retryCount: number
  manualReplayCount: number
  manualReplayBudget: number
  status: string
  aggregateType: string
  eventType: string
  lastErrorCode: string | null
  createdAt: string
}

/** Outbox 数据来源服务。 */
export type OutboxEventSource = 'auth' | 'sharing' | 'identity' | 'authorization' | 'workflow'

export interface OutboxSourceDefinition {
  key: OutboxEventSource
  label: string
  description: string
  basePath: string
}

/**
 * 单一真相：新增一个使用 Outbox 的服务时，只需在此追加一条，页面来源切换与
 * 请求路径同时生效；后端仍需在网关登记对应路由并暴露同名端点（见 spec §14.2.5
 * "新增 Outbox 使用方检查清单"）。
 */
export const OUTBOX_SOURCES: readonly OutboxSourceDefinition[] = [
  {
    key: 'auth',
    label: '认证服务',
    description: 'iam-auth-service · 登录/会话投影事件',
    basePath: '/admin/v1/auth/outbox-events',
  },
  {
    key: 'sharing',
    label: '共享服务',
    description: 'iam-sharing-service · 共享 ACL 投影事件',
    basePath: '/admin/v1/sharing/outbox-events',
  },
  {
    key: 'identity',
    label: '身份服务',
    description: 'iam-identity-service · 审批命令投影事件',
    basePath: '/admin/v1/identity/outbox-events',
  },
  {
    key: 'authorization',
    label: '授权服务',
    description: 'iam-authorization-service · 授权域 Outbox 事件',
    basePath: '/admin/v1/authorization/outbox-events',
  },
  {
    key: 'workflow',
    label: '工作流服务',
    description: 'iam-workflow-service · 审批回调死信（无重投预算，重投前须先修根因）',
    basePath: '/admin/v1/workflow/outbox-events',
  },
]

function basePathOf(source: OutboxEventSource): string {
  const definition = OUTBOX_SOURCES.find((item) => item.key === source)
  if (!definition) {
    throw new Error(`未登记的 Outbox 数据来源: ${source}`)
  }
  return definition.basePath
}

/** 查询本租户投递失败（DEAD）的 Outbox 事件。 */
export async function queryDeadOutboxEvents(
  source: OutboxEventSource,
  limit = 50,
): Promise<DeadOutboxEvent[]> {
  const { data } = await http.get<DeadOutboxEvent[]>(basePathOf(source), { params: { limit } })
  return data ?? []
}

/**
 * 人工重投：把事件从 DEAD 置回 PENDING 并把重试计数归零，实际投递仍由 Outbox relay 完成。
 *
 * 后端拒绝的两种情形：`409 IAM_OUTBOX_EVENT_NOT_DEAD`（事件正在投递/已发布，不提供强制重发）
 * 与 `409 IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED`（人工重投次数达上限，必须先修根因）。
 */
export async function replayDeadOutboxEvent(
  source: OutboxEventSource,
  outboxEventId: string,
): Promise<DeadOutboxEvent | null> {
  const { data } = await http.post<DeadOutboxEvent | null>(
    `${basePathOf(source)}/${encodeURIComponent(outboxEventId)}/replay`,
  )
  return data
}

/**
 * 受控追加人工重投额度：根因已修复但基础预算耗尽时的正式出口，替代让 DBA 手工改库。
 *
 * 需要更强的 `outbox-event:grant-budget` 权限；`reason` 必填并会落服务日志。
 * 单纯消耗预算而不修根因仍会被拒（单次与单事件累计追加量均有服务端上限）。
 */
export async function grantOutboxReplayBudget(
  source: OutboxEventSource,
  outboxEventId: string,
  payload: { grantedReplays: number; reason: string },
): Promise<DeadOutboxEvent | null> {
  const { data } = await http.post<DeadOutboxEvent | null>(
    `${basePathOf(source)}/${encodeURIComponent(outboxEventId)}/budget-grant`,
    payload,
  )
  return data
}

/**
 * 放弃死信事件（终态 `DISCARDED`）：追加额度到顶仍反复失败时的最后出口。
 *
 * 不删除数据行（保留 payload 与失败原因供审计），但事件不会再被 relay 投递，
 * 业务数据必须由人工补偿。需要 `outbox-event:discard` 权限，`reason` 必填。
 */
export async function discardOutboxEvent(
  source: OutboxEventSource,
  outboxEventId: string,
  payload: { reason: string },
): Promise<DeadOutboxEvent | null> {
  const { data } = await http.post<DeadOutboxEvent | null>(
    `${basePathOf(source)}/${encodeURIComponent(outboxEventId)}/discard`,
    payload,
  )
  return data
}
