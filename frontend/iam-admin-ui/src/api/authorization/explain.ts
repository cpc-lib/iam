import http from '@/api/client/http'
import type {
  ExplainResponse,
  SimulateAuthorizationRequest,
  SimulateAuthorizationResponse,
} from '@/types/authorization'

/** 获取脱敏决策解释：GET /admin/v1/authorization/decisions/{decisionId}/explain（404 → IAM_AUTHZ_DECISION_NOT_FOUND） */
export async function explainDecision(decisionId: string): Promise<ExplainResponse> {
  const { data } = await http.get<ExplainResponse>(
    `/admin/v1/authorization/decisions/${decisionId}/explain`,
  )
  return data
}

/** 在线授权模拟器（DEF-181）：POST /admin/v1/authorization/simulate */
export async function simulateAuthorization(
  req: SimulateAuthorizationRequest,
): Promise<SimulateAuthorizationResponse> {
  const { data } = await http.post<SimulateAuthorizationResponse>(
    '/admin/v1/authorization/simulate',
    req,
  )
  return {
    ...data,
    decisionId: String(data.decisionId),
    matchedGrantIds: (data.matchedGrantIds ?? []).map((id) => String(id)),
    obligations: data.obligations ?? {},
    sanitizedSteps: data.sanitizedSteps ?? [],
  }
}
