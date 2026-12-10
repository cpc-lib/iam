import http from '@/api/client/http'
import type { ExplainResponse } from '@/types/authorization'

/** 获取脱敏决策解释：GET /admin/v1/authorization/decisions/{decisionId}/explain（404 → IAM_AUTHZ_DECISION_NOT_FOUND） */
export async function explainDecision(decisionId: string): Promise<ExplainResponse> {
  const { data } = await http.get<ExplainResponse>(
    `/admin/v1/authorization/decisions/${decisionId}/explain`,
  )
  return data
}
