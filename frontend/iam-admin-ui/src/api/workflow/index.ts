import http from '@/api/client/http'
import type {
  AddSignMode,
  BpmnValidationResult,
  ReturnableNode,
  ReturnTargetType,
  RoutePreviewResult,
  WorkflowCcItem,
  WorkflowInstanceDetail,
  WorkflowInstanceItem,
  WorkflowModelItem,
  WorkflowRouteItem,
  WorkflowTaskItem,
} from '@/types/workflow'

// ===== 模型与路由管理 (/admin/v1/workflow/**) =====

export interface WorkflowEngineInfo {
  engineType: 'FLOWABLE' | 'NATIVE'
  displayName: string
  supportsBpmn20: boolean
  supportedModes: string[]
}

export async function getWorkflowEngineInfo(): Promise<WorkflowEngineInfo> {
  const { data } = await http.get<WorkflowEngineInfo>('/admin/v1/workflow/engine-info')
  return data
}

export async function listWorkflowModels(tenantId: string, status?: string): Promise<WorkflowModelItem[]> {
  const { data } = await http.get<WorkflowModelItem[]>('/admin/v1/workflow/models', {
    params: { tenantId, status },
  })
  return data
}

export async function getWorkflowModel(tenantId: string, id: string): Promise<WorkflowModelItem> {
  const { data } = await http.get<WorkflowModelItem>(`/admin/v1/workflow/models/${id}`, {
    params: { tenantId },
  })
  return data
}

export async function validateWorkflowBpmn(bpmnXml: string): Promise<BpmnValidationResult> {
  const { data } = await http.post<BpmnValidationResult>('/admin/v1/workflow/models/validate', { bpmnXml })
  return data
}

export async function createWorkflowModel(payload: {
  tenantId: string
  modelKey: string
  modelName: string
  category?: string
  description?: string
  bpmnXml: string
}): Promise<WorkflowModelItem> {
  const { data } = await http.post<WorkflowModelItem>('/admin/v1/workflow/models', payload)
  return data
}

export async function updateWorkflowModel(
  id: string,
  payload: {
    tenantId: string
    modelName?: string
    category?: string
    description?: string
    bpmnXml: string
  },
): Promise<WorkflowModelItem> {
  const { data } = await http.put<WorkflowModelItem>(`/admin/v1/workflow/models/${id}`, payload)
  return data
}

export async function publishWorkflowModel(tenantId: string, id: string): Promise<WorkflowModelItem> {
  const { data } = await http.post<WorkflowModelItem>(`/admin/v1/workflow/models/${id}/publish`, null, {
    params: { tenantId },
  })
  return data
}

export async function disableWorkflowModel(tenantId: string, id: string): Promise<WorkflowModelItem> {
  const { data } = await http.post<WorkflowModelItem>(`/admin/v1/workflow/models/${id}/disable`, null, {
    params: { tenantId },
  })
  return data
}

export async function listWorkflowRoutes(
  tenantId: string,
  requestType?: string,
  status?: string,
): Promise<WorkflowRouteItem[]> {
  const { data } = await http.get<WorkflowRouteItem[]>('/admin/v1/workflow/routes', {
    params: { tenantId, requestType, status },
  })
  return data
}

export async function createWorkflowRoute(payload: {
  tenantId: string
  routeName: string
  requestType: string
  priority?: number
  matchConditionJson?: string | null
  modelKey: string
}): Promise<WorkflowRouteItem> {
  const { data } = await http.post<WorkflowRouteItem>('/admin/v1/workflow/routes', payload)
  return data
}

export async function updateWorkflowRoute(
  id: string,
  payload: {
    tenantId: string
    routeName: string
    requestType: string
    priority?: number
    matchConditionJson?: string | null
    modelKey: string
    status?: string
  },
): Promise<WorkflowRouteItem> {
  const { data } = await http.put<WorkflowRouteItem>(`/admin/v1/workflow/routes/${id}`, payload)
  return data
}

export async function deleteWorkflowRoute(tenantId: string, id: string): Promise<void> {
  await http.delete(`/admin/v1/workflow/routes/${id}`, { params: { tenantId } })
}

export async function previewWorkflowRoute(payload: {
  tenantId: string
  requestType: string
  targetId?: string
  durationHours?: number
  applicantDepartmentId?: string
  applicantPositionId?: string
}): Promise<RoutePreviewResult> {
  const { data } = await http.post<RoutePreviewResult>('/admin/v1/workflow/routes/preview', payload)
  return data
}

// ===== 审批工作台 (/api/v1/workflow/**) =====

export async function listPendingWorkflowTasks(tenantId: string, userId: string): Promise<WorkflowTaskItem[]> {
  const { data } = await http.get<WorkflowTaskItem[]>('/api/v1/workflow/tasks/pending', {
    params: { tenantId, userId },
  })
  return data
}

export async function listHandledWorkflowTasks(tenantId: string, userId: string): Promise<WorkflowTaskItem[]> {
  const { data } = await http.get<WorkflowTaskItem[]>('/api/v1/workflow/tasks/handled', {
    params: { tenantId, userId },
  })
  return data
}

export async function listMySubmittedInstances(
  tenantId: string,
  userId: string,
  status?: string,
): Promise<WorkflowInstanceItem[]> {
  const { data } = await http.get<WorkflowInstanceItem[]>('/api/v1/workflow/instances/my-submitted', {
    params: { tenantId, userId, status },
  })
  return data
}

export async function getWorkflowInstanceDetail(
  tenantId: string,
  businessKey: string,
): Promise<WorkflowInstanceDetail> {
  const { data } = await http.get<WorkflowInstanceDetail>(`/api/v1/workflow/instances/${businessKey}`, {
    params: { tenantId },
  })
  return data
}

export async function getMyWorkflowInstanceDetail(
  tenantId: string,
  businessKey: string,
  userId?: string,
): Promise<WorkflowInstanceDetail> {
  const { data } = await http.get<WorkflowInstanceDetail>(`/api/v1/workflow/instances/my/${businessKey}`, {
    params: { tenantId, userId },
  })
  return data
}

export async function listMyCcRecords(
  tenantId: string,
  userId: string,
  readStatus?: string,
): Promise<WorkflowCcItem[]> {
  const { data } = await http.get<WorkflowCcItem[]>('/api/v1/workflow/cc/my-records', {
    params: { tenantId, userId, readStatus },
  })
  return data
}

export async function markCcRecordRead(tenantId: string, id: string, userId: string): Promise<boolean> {
  const { data } = await http.post<boolean>(`/api/v1/workflow/cc/${id}/read`, null, {
    params: { tenantId, userId },
  })
  return data
}

export async function listReturnableNodes(tenantId: string, taskId: string): Promise<ReturnableNode[]> {
  const { data } = await http.get<ReturnableNode[]>(`/api/v1/workflow/tasks/${taskId}/returnable-nodes`, {
    params: { tenantId },
  })
  return data
}

export async function approveWorkflowTask(
  taskId: string,
  payload: { tenantId: string; operatorUserId: string; comment?: string },
): Promise<void> {
  await http.post(`/api/v1/workflow/tasks/${taskId}/approve`, payload)
}

export async function rejectWorkflowTask(
  taskId: string,
  payload: { tenantId: string; operatorUserId: string; comment?: string },
): Promise<void> {
  await http.post(`/api/v1/workflow/tasks/${taskId}/reject`, payload)
}

export async function returnWorkflowTask(
  taskId: string,
  payload: {
    tenantId: string
    operatorUserId: string
    targetType: ReturnTargetType
    targetActivityId?: string
    comment?: string
  },
): Promise<void> {
  await http.post(`/api/v1/workflow/tasks/${taskId}/return`, payload)
}

export async function transferWorkflowTask(
  taskId: string,
  payload: { tenantId: string; operatorUserId: string; targetUserId: string; comment?: string },
): Promise<void> {
  await http.post(`/api/v1/workflow/tasks/${taskId}/transfer`, payload)
}

export async function addSignWorkflowTask(
  taskId: string,
  payload: {
    tenantId: string
    operatorUserId: string
    mode: AddSignMode
    additionalUserIds: string[]
    comment?: string
  },
): Promise<void> {
  await http.post(`/api/v1/workflow/tasks/${taskId}/add-sign`, payload)
}
