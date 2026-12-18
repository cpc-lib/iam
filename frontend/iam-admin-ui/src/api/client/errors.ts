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
  IAM_TENANT_RATE_LIMIT_EXCEEDED: '当前租户接口调用频率已达配额上限，请稍后再试',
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
  IAM_PRIMARY_ASSIGNMENT_REQUIRED: '存在生效任职时必须且仅能指定一个主部门',
  IAM_ASSIGNMENT_CONFLICT: '该用户已存在相同的生效部门与岗位任职记录',
  IAM_PRIMARY_ASSIGNMENT_CONFLICT: '存在其他生效兼职或借调任职时不可直接解除主部门，请先切换新主部门',
  IAM_ASSIGNMENT_TARGET_INVALID: '所选部门或岗位不存在、跨租户或已停用',
  IAM_APPROVAL_DEPARTMENT_NOT_ASSIGNED: '所选业务发起部门不在申请人当前有效任职部门中',
  IAM_POSITION_IN_USE: '该岗位仍存在生效任职人员（含兼岗），禁止删除',
  IAM_ORG_HAS_MEMBERS: '该部门仍存在生效成员（含兼职或借调），禁止删除',
  IAM_ORG_HAS_CHILDREN: '该部门下仍存在子部门，禁止删除',
  IAM_ORGANIZATION_SERVICE_UNAVAILABLE: '组织机构服务暂不可用，无法校验目标部门与岗位',
  IAM_PLATFORM_ADMIN_REQUIRED: '该操作仅限平台根租户超级管理员执行',
  IAM_ROOT_TENANT_PROTECTED: '平台根租户受系统保护，禁止修改其菜单授权或套餐',
  IAM_PLATFORM_ONLY_MENU_FORBIDDEN: '禁止将平台控制面专属菜单下发给普通企业租户',
  IAM_TENANT_MENU_EXCEEDS_ENTITLEMENT: '所选菜单超出当前租户已被平台授权的菜单边界',
  IAM_TENANT_ENTITLEMENT_VERSION_CONFLICT: '该租户的菜单授权版本已被其他管理员更新，请刷新后重试',
  IAM_TENANT_PACKAGE_IN_USE: '该租户套餐仍有绑定租户，禁止删除',
  IAM_TENANT_PACKAGE_DISABLED: '目标租户套餐已停用，请选择生效中的套餐',
  IAM_TENANT_PACKAGE_NOT_FOUND: '目标租户套餐不存在',
  IAM_TENANT_ENTITLEMENT_DENIED: '当前租户未被平台授权使用该功能菜单',
  IAM_TENANT_QUOTA_EXCEEDED: '当前租户已达到资源配额上限（用户数或角色数），请联系平台管理员扩容',
  IAM_OFFBOARDING_ALREADY_ACTIVE: '该租户已存在进行中或已完成的解约擦除流程',
  IAM_OFFBOARDING_NOT_FOUND: '未找到处于冷静期中的租户解约任务',
  IAM_OFFBOARDING_COOLING_ACTIVE: '解约冷静期尚未结束，暂不可执行最终数据擦除',
  IAM_OFFBOARDING_CONFIRM_MISMATCH: '确认输入的租户编码与目标租户不一致，已拦截擦除操作',
  IAM_INVITATION_INVALID: '激活令牌无效、已被使用或账号状态不满足激活条件',
  IAM_INVITATION_EXPIRED: '激活令牌已过期，请联系租户管理员重新生成激活链接',
  IAM_DEPENDENCY_CIRCUIT_OPEN: '下游核心依赖服务熔断保护已触发，按 Fail-Closed 策略拒绝请求，请稍后重试',
  IAM_DEPENDENCY_BULKHEAD_FULL: '下游服务并发舱壁已满载，请稍后重试',
  IAM_GUEST_SHARE_INVALID: '外部分享链接无效或不存在',
  IAM_GUEST_SHARE_REVOKED: '该外部分享链接已被撤销',
  IAM_GUEST_SHARE_EXPIRED: '该外部分享链接已过期',
  IAM_GUEST_SHARE_EXHAUSTED: '该外部分享链接访问次数已达上限',
  IAM_GUEST_SHARE_PASSCODE_INVALID: '提取码不正确，请核对后重试',
  IAM_OIDC_INVALID_CLIENT: 'OIDC 客户端未注册、已停用或密钥校验失败',
  IAM_OIDC_INVALID_GRANT: 'OIDC 授权码无效、已过期、已被消费或 PKCE 校验失败',
  IAM_OIDC_INVALID_REDIRECT_URI: '回调地址未在客户端白名单中注册',
  IAM_FILE_SIZE_LIMIT_EXCEEDED: '文件大小超出平台 50 GiB 单文件上限',
  IAM_FILE_ACCESS_DENIED: '您无权访问或删除其他用户拥有的私有文件',
  IAM_DATA_SCOPE_NOT_FOUND: '数据范围不存在或已删除',
  IAM_FIELD_POLICY_NOT_FOUND: '字段策略不存在或已删除',
  IAM_GUEST_SHARE_LOCKED: '提取码连续错误次数过多，该分享链接已临时锁定',
  IAM_MFA_TOTP_REQUIRED: '当前账号已开启双因素认证，请输入 6 位 TOTP 验证码',
  IAM_MFA_ENROLLMENT_REQUIRED: '当前租户已强制要求开启双因素认证，请先完成 TOTP 绑定',
  IAM_TOTP_ALREADY_ACTIVE: '当前账号已启用双因素认证，请先验证停用后再重新绑定',
  IAM_CROSS_TENANT_IDENTITY_LINK_FORBIDDEN: '跨租户自然人身份关联需平台超管授权或本人核验',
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
