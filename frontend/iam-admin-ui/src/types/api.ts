/**
 * 后端统一响应封包（SPEC §1.6，实现见 `cc.ivera.iam.common.web.ApiResponse`）：
 * - 成功：`{ success: true, code: 'OK' | 'CREATED' | 'ACCEPTED', message?, data?, traceId }`
 * - 失败：`{ success: false, code, message?, traceId }`
 *
 * 后端对 null 成员使用 `@JsonInclude(NON_NULL)` 序列化，因此：
 * - 失败响应不再输出 `data: null`（旧实现会输出该键），`data` 一律缺失；
 * - 成功响应无返回体时（如审批动作仅返回状态）省略 `data` 键；
 * - `message` 仅在有服务端文案时出现，成功响应的 `ok()` 不再固定返回 `"success"`。
 */
export type TraceId = string

export type ApiErrorCode = string

export interface ApiResponse<T> {
  success: boolean
  code: ApiErrorCode
  message?: string
  data?: T
  traceId: TraceId
}
