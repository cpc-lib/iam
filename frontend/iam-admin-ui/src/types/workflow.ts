export type WorkflowModelStatus = 'DRAFT' | 'PUBLISHED' | 'DISABLED'
export type WorkflowInstanceStatus =
  | 'IN_PROGRESS'
  | 'RETURNED_FOR_REVISION'
  | 'APPROVED'
  | 'REJECTED'
  | 'CANCELLED'
  | 'GRANT_BLOCKED_SOD'

export type ApprovalMode = 'OR_SIGN' | 'AND_SIGN' | 'QUORUM_COUNT' | 'QUORUM_PERCENT'
export type AssigneeStrategy =
  | 'SPECIFIC_USERS'
  | 'ROLE_MEMBERS'
  | 'DEPT_LEADER'
  | 'POSITION_HOLDERS'
  | 'TEAM_ADMIN'
export type EmptyAssigneePolicy = 'BLOCK' | 'FALLBACK_APPROVER'
export type ReturnTargetType = 'PREVIOUS_NODE' | 'SPECIFIC_NODE' | 'APPLICANT'
export type AddSignMode = 'BEFORE' | 'AFTER'

export interface WorkflowModelItem {
  id: string
  tenantId: string
  modelKey: string
  modelName: string
  category: string
  description: string
  bpmnXml: string
  status: WorkflowModelStatus
  latestDeploymentId?: string | null
  latestProcessDefId?: string | null
  latestVersion: number
  version: number
  createdAt: string
  updatedAt: string
}

export interface WorkflowRouteItem {
  id: string
  tenantId: string
  routeName: string
  requestType: 'ROLE_ASSIGN' | 'TEAM_ROLE_ASSIGN' | 'RESOURCE_SHARE'
  priority: number
  matchConditionJson?: string | null
  modelKey: string
  processDefinitionKey: string
  status: 'ACTIVE' | 'DISABLED'
  version: number
  createdAt: string
  updatedAt: string
}

export interface ApprovalNodeExtension {
  activityId: string
  activityName: string
  nodeType: string
  approvalMode: ApprovalMode
  quorumThreshold: number
  assigneeStrategy: AssigneeStrategy
  assigneeConfigJson?: string | null
  emptyAssigneePolicy: EmptyAssigneePolicy
  fallbackConfigJson?: string | null
  allowReturn: boolean
  allowTransfer: boolean
  allowAddSign: boolean
  ccConfigJson?: string | null
}

export interface RoutePreviewResult {
  matched: boolean
  routeName?: string | null
  modelKey?: string | null
  processDefinitionKey?: string | null
  nodes: ApprovalNodeExtension[]
  blockReason?: string | null
}

export interface BpmnValidationResult {
  valid: boolean
  errors: string[]
}

export interface WorkflowTaskItem {
  taskId: string
  processInstanceId: string
  businessKey: string | null
  activityId: string
  activityName: string
  assigneeUserId: string
  ownerUserId?: string | null
  delegationState?: string | null
  nodeType: string
  approvalMode: ApprovalMode
  allowReturn: boolean
  allowTransfer: boolean
  allowAddSign: boolean
  requestType: string | null
  applicantUserId: string | null
  targetId: string | null
  targetName: string | null
  justification: string | null
  durationHours: number
  createdAt: string | null
  endTime?: string | null
}

export interface WorkflowInstanceItem {
  id: string
  tenantId: string
  processInstanceId: string
  processDefinitionId: string
  workflowKey: string
  workflowVersion: number
  businessKey: string
  requestType: string
  applicantUserId: string
  targetId: string
  targetName: string
  justification: string
  durationHours: number
  status: WorkflowInstanceStatus
  startedAt: string
  completedAt?: string | null
}

export interface WorkflowActionLogItem {
  id: string
  processInstanceId: string
  businessKey: string
  taskId?: string | null
  activityId?: string | null
  activityName?: string | null
  actionType: string
  operatorUserId: string
  targetUserId?: string | null
  comment?: string | null
  detailJson?: string | null
  createdAt: string
}

export interface WorkflowCcItem {
  id: string
  processInstanceId: string
  businessKey: string
  activityId: string
  activityName?: string | null
  ccUserId: string
  readStatus: 'UNREAD' | 'READ'
  readAt?: string | null
  createdAt: string
}

export interface WorkflowHighlightData {
  completedActivityIds: string[]
  activeActivityIds: string[]
  rejectedActivityIds: string[]
  completedFlowIds: string[]
}

export interface WorkflowInstanceDetail {
  instance: WorkflowInstanceItem
  actionLogs: WorkflowActionLogItem[]
  bpmnXml: string
  highlight: WorkflowHighlightData
}

export interface ReturnableNode {
  activityId: string
  activityName: string
  nodeType: string
}
