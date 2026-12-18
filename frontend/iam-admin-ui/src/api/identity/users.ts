import http from '@/api/client/http'
import type {
  CreateUserRequest,
  DisableUserCommand,
  ReplaceUserAssignmentsRequest,
  UpdateUserRequest,
  UserAssignmentInput,
  UserAssignmentItem,
  UserDetail,
  UserListPage,
  UserResponse,
} from '@/types/identity'
import { newIdempotencyKey } from './idempotency'

export interface ListUsersParams {
  tenantId?: string
  keyword?: string
  page?: number
  size?: number
  departmentId?: string
  positionId?: string
  status?: string
}

interface RawUserPageResponse {
  records?: UserDetail[]
  items?: UserDetail[]
  total?: number | string
  page?: number
  size?: number
  pageSize?: number
  totalPages?: number
}

function normalizeAssignment(raw: UserAssignmentItem): UserAssignmentItem {
  return {
    ...raw,
    id: String(raw.id),
    userId: String(raw.userId),
    departmentId: String(raw.departmentId),
    positionId: raw.positionId != null ? String(raw.positionId) : null,
    reportingManagerId: raw.reportingManagerId != null ? String(raw.reportingManagerId) : null,
    sortOrder: Number(raw.sortOrder ?? 0),
    version: Number(raw.version ?? 0),
  }
}

function normalizeUserDetail(item: UserDetail, fallbackTenantId?: string): UserDetail {
  const assignments = Array.isArray(item.assignments)
    ? item.assignments.map(normalizeAssignment)
    : []
  const primaryAssignment = item.primaryAssignment
    ? normalizeAssignment(item.primaryAssignment)
    : assignments.find((a) => a.isPrimary) ?? null
  return {
    ...item,
    userId: String(item.userId || (item as { id?: string | number }).id || ''),
    realName: item.realName || (item as { displayName?: string }).displayName || '',
    tenantId: String(item.tenantId || fallbackTenantId || ''),
    departmentId: primaryAssignment?.departmentId ?? (item.departmentId != null ? String(item.departmentId) : null),
    positionId: primaryAssignment?.positionId ?? (item.positionId != null ? String(item.positionId) : null),
    primaryAssignment,
    assignments,
  }
}

/** 分页查询用户列表（GET /admin/v1/users） */
export async function listUsers(params: ListUsersParams): Promise<UserListPage> {
  const { data } = await http.get<RawUserPageResponse>('/admin/v1/users', {
    params: {
      ...params,
      pageSize: params.size ?? 20,
    },
  })
  const rawList = data?.records ?? data?.items ?? []
  const records: UserDetail[] = rawList.map((item) => normalizeUserDetail(item, params.tenantId))
  return {
    records,
    total: Number(data?.total ?? records.length),
    page: Number(data?.page ?? 1),
    size: Number(data?.size ?? data?.pageSize ?? 20),
    totalPages: Number(data?.totalPages ?? 1),
  }
}

/** 查询租户下的用户总数（支持 listUsers 即时统计与 /count 优雅降级） */
export async function getUserCount(tenantId?: string): Promise<number> {
  try {
    const res = await listUsers({ tenantId, page: 1, size: 1 })
    return res.total
  } catch {
    try {
      const { data } = await http.get<number>('/admin/v1/users/count', {
        params: tenantId ? { tenantId } : undefined,
      })
      return typeof data === 'number' ? data : Number(data ?? 0)
    } catch {
      return 0
    }
  }
}

/** 查询用户详情（GET /admin/v1/users/{userId}） */
export async function getUserDetail(userId: string, tenantId: string): Promise<UserDetail> {
  const { data } = await http.get<UserDetail>(`/admin/v1/users/${userId}`, {
    params: { tenantId },
  })
  return normalizeUserDetail(data, tenantId)
}

/** 查询用户部门与岗位任职列表（GET /admin/v1/users/{userId}/assignments） */
export async function listUserAssignments(
  userId: string,
  tenantId: string,
  includeHistory = false,
): Promise<UserAssignmentItem[]> {
  const { data } = await http.get<UserAssignmentItem[]>(`/admin/v1/users/${userId}/assignments`, {
    params: { tenantId, includeHistory },
  })
  return (data ?? []).map(normalizeAssignment)
}

/** 声明式全量同步用户多部门任职（PUT /admin/v1/users/{userId}/assignments） */
export async function replaceUserAssignments(
  userId: string,
  tenantId: string,
  req: ReplaceUserAssignmentsRequest,
): Promise<UserAssignmentItem[]> {
  const { data } = await http.put<UserAssignmentItem[]>(`/admin/v1/users/${userId}/assignments`, req, {
    params: { tenantId },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return (data ?? []).map(normalizeAssignment)
}

/** 新增单条任职记录（POST /admin/v1/users/{userId}/assignments） */
export async function addUserAssignment(
  userId: string,
  tenantId: string,
  input: UserAssignmentInput,
): Promise<UserAssignmentItem> {
  const { data } = await http.post<UserAssignmentItem>(`/admin/v1/users/${userId}/assignments`, input, {
    params: { tenantId },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return normalizeAssignment(data)
}

/** 解除单条任职记录（DELETE /admin/v1/users/{userId}/assignments/{assignmentId}） */
export async function removeUserAssignment(
  userId: string,
  assignmentId: string,
  tenantId: string,
): Promise<void> {
  await http.delete(`/admin/v1/users/${userId}/assignments/${assignmentId}`, {
    params: { tenantId },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
}

/** 原子切换主部门（POST /admin/v1/users/{userId}/assignments/{assignmentId}/set-primary） */
export async function setPrimaryUserAssignment(
  userId: string,
  assignmentId: string,
  tenantId: string,
  revokePreviousPrimary = false,
): Promise<UserAssignmentItem[]> {
  const { data } = await http.post<UserAssignmentItem[]>(
    `/admin/v1/users/${userId}/assignments/${assignmentId}/set-primary`,
    { revokePreviousPrimary },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return (data ?? []).map(normalizeAssignment)
}

/** 更新用户信息与部门岗位归属（PUT /admin/v1/users/{userId}） */
export async function updateUser(
  userId: string,
  tenantId: string,
  req: UpdateUserRequest,
): Promise<UserResponse> {
  const payload = {
    ...req,
    displayName: req.displayName ?? req.realName ?? '',
    version: req.version ?? 0,
  }
  const { data } = await http.put<UserResponse>(`/admin/v1/users/${userId}`, payload, {
    params: { tenantId },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return data
}

/** 创建租户用户（POST /admin/v1/users → 201） */
export async function createUser(req: CreateUserRequest, tenantId?: string): Promise<UserResponse> {
  const { data } = await http.post<UserResponse>('/admin/v1/users', req, {
    params: tenantId ? { tenantId } : undefined,
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return data
}

export interface EnableUserCommand {
  version?: number
  reason?: string
}

/** 启用用户（POST /admin/v1/users/{userId}/enable → 200） */
export async function enableUser(
  userId: string,
  tenantId: string,
  cmd?: EnableUserCommand,
): Promise<UserResponse> {
  const { data } = await http.post<UserResponse>(
    `/admin/v1/users/${userId}/enable`,
    cmd || { version: 0, reason: '管理员启用账号' },
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return data
}

/** 停用用户并使其会话失效（POST /admin/v1/users/{userId}/disable → 200） */
export async function disableUser(userId: string, req: DisableUserCommand, tenantId?: string): Promise<UserResponse> {
  const { data } = await http.post<UserResponse>(`/admin/v1/users/${userId}/disable`, req, {
    params: tenantId ? { tenantId } : undefined,
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
  return data
}

/** 强退用户所有会话（POST /admin/v1/users/{userId}/sessions/kick → 200） */
export async function kickUserSessions(userId: string, tenantId: string): Promise<void> {
  await http.post(`/admin/v1/users/${userId}/sessions/kick`, null, {
    params: { tenantId },
    headers: { 'Idempotency-Key': newIdempotencyKey() },
  })
}

export interface ResetUserPasswordRequest {
  newPassword?: string
  reason?: string
}

export interface ResetUserPasswordResult {
  userId: string
  tenantId: string
  newPassword: string
  isTemporary: boolean
}

/** 重置用户密码（POST /admin/v1/users/{userId}/reset-password） */
export async function resetUserPassword(
  userId: string,
  tenantId: string,
  req?: ResetUserPasswordRequest,
): Promise<ResetUserPasswordResult> {
  const { data } = await http.post<ResetUserPasswordResult>(
    `/admin/v1/users/${userId}/reset-password`,
    req || {},
    {
      params: { tenantId },
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return data
}

export interface BatchImportUserRow {
  displayName: string
  identityType?: 'USERNAME' | 'EMAIL' | 'PHONE'
  identityValue: string
  initialPassword?: string
  email?: string
  phone?: string
  departmentId?: string
  positionId?: string
}

export interface BatchImportItemResult {
  rowNumber: number
  identityValue?: string | null
  success: boolean
  userId?: string | null
  errorCode?: string | null
  errorMessage?: string | null
}

export interface BatchImportUsersReport {
  totalCount: number
  succeededCount: number
  failedCount: number
  items: BatchImportItemResult[]
}

/** 批量导入用户（DEF-182 ①：POST /admin/v1/users/batch-import） */
export async function batchImportUsers(
  users: BatchImportUserRow[],
  tenantId?: string,
): Promise<BatchImportUsersReport> {
  const { data } = await http.post<BatchImportUsersReport>(
    '/admin/v1/users/batch-import',
    { users },
    {
      params: tenantId ? { tenantId } : undefined,
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return data
}

export interface IssueInvitationResult {
  invitationId: string
  tenantId: string
  userId: string
  activationToken: string
  expiresAt: string
}

/** 为 INVITED 状态用户生成一次性激活令牌（DEF-173 ④：POST /admin/v1/users/{userId}/invite） */
export async function issueUserInvitation(
  userId: string,
  tenantId?: string,
  ttlHours = 72,
): Promise<IssueInvitationResult> {
  const { data } = await http.post<IssueInvitationResult>(
    `/admin/v1/users/${userId}/invite`,
    { ttlHours },
    {
      params: tenantId ? { tenantId } : undefined,
      headers: { 'Idempotency-Key': newIdempotencyKey() },
    },
  )
  return data
}

export interface ActivateInvitationResult {
  tenantId: string
  tenantCode: string
  userId: string
  status: string
}

/** 受邀用户激活账号并设置初始密码（DEF-173 ④：POST /api/v1/invitations/activate） */
export async function activateUserInvitation(payload: {
  tenantCode: string
  token: string
  newPassword: string
}): Promise<ActivateInvitationResult> {
  const { data } = await http.post<ActivateInvitationResult>('/api/v1/invitations/activate', payload)
  return data
}

export interface UserCursorPage {
  items: UserDetail[]
  nextCursor: string | null
  hasMore: boolean
  limit: number
}

/** 游标分页查询用户列表（DEF-182 ②：GET /admin/v1/users/cursor） */
export async function listUsersByCursor(params: {
  tenantId?: string
  keyword?: string
  departmentId?: string
  positionId?: string
  status?: string
  cursor?: string | null
  limit?: number
}): Promise<UserCursorPage> {
  const { data } = await http.get<UserCursorPage>('/admin/v1/users/cursor', {
    params: {
      ...(params.tenantId ? { tenantId: params.tenantId } : {}),
      ...(params.keyword ? { keyword: params.keyword } : {}),
      ...(params.departmentId ? { departmentId: params.departmentId } : {}),
      ...(params.positionId ? { positionId: params.positionId } : {}),
      ...(params.status ? { status: params.status } : {}),
      ...(params.cursor ? { cursor: params.cursor } : {}),
      limit: params.limit ?? 20,
    },
  })
  return {
    items: (data.items ?? []).map((item) => normalizeUserDetail(item, params.tenantId)),
    nextCursor: data.nextCursor ?? null,
    hasMore: Boolean(data.hasMore),
    limit: data.limit ?? (params.limit ?? 20),
  }
}
