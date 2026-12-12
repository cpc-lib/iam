import type { AxiosError } from 'axios'
import type { ApiErrorCode, ApiResponse, TraceId } from '@/types/api'

/** 常见错误码的中文文案（未命中时回退服务端 message） */
const ERROR_MESSAGES: Record<string, string> = {
  IAM_AUTH_INVALID_CREDENTIALS: '用户名或密码不正确',
  IAM_AUTHENTICATION_FAILED: '身份认证失败，请检查账号或密码',
  IAM_AUTH_LOGIN_DELIVERY_INVALID: '登录会话交付校验失败，请重新登录',
  IAM_AUTH_PASSWORD_CHANGE_REJECTED: '密码修改被拒绝，请确认当前密码是否正确',
  IAM_AUTH_PASSWORD_POLICY_VIOLATION: '新密码不符合安全策略要求（长度需在 8-128 位之间）',
  IAM_AUTH_TOKEN_EXPIRED: '登录已过期，请重新登录',
  IAM_AUTH_SESSION_EXPIRED: '会话已失效，请重新登录',
  IAM_AUTH_UNAUTHENTICATED: '请先登录',
  IAM_AUTH_ACCESS_DENIED: '没有权限执行此操作',
  IAM_PERMISSION_DENIED: '没有权限执行此操作',
  IAM_INVALID_REQUEST: '请求参数不合法，请检查后重试',
  IAM_USER_DISABLED: '账号已被禁用，请联系管理员',
  IAM_TENANT_NOT_FOUND: '租户不存在',
  IAM_TENANT_DISABLED: '租户已被停用，请联系管理员',
  IAM_RATE_LIMIT_EXCEEDED: '操作过于频繁，请稍后再试',
  IAM_VALIDATION_FAILED: '请求参数有误，请检查后重试',
  IAM_NOT_FOUND: '请求的资源不存在',
  IAM_CONFLICT: '数据已变更，请刷新后重试',
  IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: '未配置激活的审批流程，按安全策略禁止提交，请先在「审批流程配置」中发布流程并绑定路由',
  IAM_APPROVAL_NO_ELIGIBLE_APPROVER: '审批节点未解析到可用审批人（已自动剔除申请人防自审），按 Fail-Closed 策略阻断',
  IAM_APPROVAL_SELF_FORBIDDEN: '禁止自审、转办给自己或加签申请人本人',
  IAM_APPROVAL_TASK_NOT_ASSIGNED: '当前用户不是该待办任务的指派审批人',
  IAM_APPROVAL_ACTION_NOT_ALLOWED: '当前审批节点未开启此操作或目标节点不合法',
  IAM_WORKFLOW_BPMN_SECURITY_VIOLATION: 'BPMN 流程定义未通过安全校验（请检查条件表达式与节点配置）',
  IAM_WORKFLOW_ENGINE_UNAVAILABLE: '审批工作流引擎服务暂不可用，请稍后重试',
  IAM_WORKFLOW_ACCESS_DENIED: '无权查看非本人参与的审批流程详情',
  IAM_SOD_CONFLICT_VIOLATION: '触发职责分离（SoD）互斥策略冲突，已拒绝申请',
  IAM_TENANT_CONTEXT_MISMATCH: '请求租户与当前认证上下文不一致，已被安全拦截',
  IAM_SUBJECT_CONTEXT_MISMATCH: '操作人身份与当前认证上下文不一致，已被安全拦截',
  IAM_AUTHENTICATION_REQUIRED: '登录状态已失效或缺少可信认证上下文，请重新登录',
  IAM_AUTHORIZATION_DENIED: '当前账号缺少执行该操作的授权权限',
  IAM_AUTHORIZATION_UNAVAILABLE: '授权判定服务暂不可用，按安全策略拒绝请求，请稍后重试',
  IAM_BOOTSTRAP_TOKEN_REQUIRED: '缺少或无效的租户冷启动引导令牌（X-IAM-Bootstrap-Token）',
  IAM_SHARE_ACCESS_DENIED: '无权访问该分享记录',
  IAM_FILE_LOCKED: '文件已被锁定、状态不满足或引用关系不匹配，无法访问',
  IAM_AUDIT_ARCHIVE_NOT_CONFIGURED: '审计冷归档存储尚未启用或未配置，请联系运维启用 RustFS 归档',
  IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED: '归档时间范围超过允许上限，请缩小起止时间窗口后重试',
}

/** 统一的业务/网络错误：携带 code / traceId / status，UI 层用 resolveErrorMessage 转成文案 */
export class ApiError extends Error {
  readonly code: ApiErrorCode
  readonly traceId?: TraceId
  readonly status?: number

  constructor(
    code: ApiErrorCode,
    message: string,
    options?: { traceId?: TraceId; status?: number },
  ) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.traceId = options?.traceId
    this.status = options?.status
  }

  static fromEnvelope(body: Partial<ApiResponse<unknown>>, status?: number): ApiError {
    const code = body.code ?? 'UNKNOWN'
    const fallback = ERROR_MESSAGES[code] ?? `请求失败（${code}）`
    return new ApiError(code, body.message || fallback, {
      traceId: body.traceId,
      status,
    })
  }

  static fromAxiosError(error: AxiosError): ApiError {
    const status = error.response?.status
    const headerTraceId =
      typeof error.response?.headers?.['x-trace-id'] === 'string'
        ? error.response.headers['x-trace-id']
        : undefined
    const body = error.response?.data
    if (body && typeof body === 'object' && 'code' in body) {
      const envelope = body as Partial<ApiResponse<unknown>>
      return ApiError.fromEnvelope(
        { ...envelope, traceId: envelope.traceId ?? headerTraceId },
        status,
      )
    }
    if (error.code === 'ECONNABORTED') {
      return new ApiError('REQUEST_TIMEOUT', '请求超时，请稍后重试', {
        status,
        traceId: headerTraceId,
      })
    }
    if (!error.response) {
      return new ApiError('NETWORK_ERROR', '网络异常，请检查网络后重试')
    }
    return new ApiError(`HTTP_${status ?? 'UNKNOWN'}`, `请求失败（${status ?? '未知错误'}）`, {
      status,
      traceId: headerTraceId,
    })
  }
}

/** 将任意异常转换为用户可读的中文文案 */
export function resolveErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return ERROR_MESSAGES[error.code] ?? error.message
  }
  if (error instanceof Error && error.message) {
    return error.message
  }
  return '请求失败，请稍后重试'
}
