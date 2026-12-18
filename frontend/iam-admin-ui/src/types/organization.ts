/** 命令接口通用的创建/更新响应（openapi-code-phase-02-policy.yaml EntityResponse，ID 归一化为字符串） */
export interface EntityCreated {
  id: string
  version: number
  status: string
}

/** POST /admin/v1/organizations 请求体 */
export interface CreateOrganizationRequest {
  orgCode: string
  orgName: string
  parentId?: string | null
  leaderUserId?: string | null
}

/** GET /admin/v1/teams 持久化团队列表项（DEF-178 / DEF-181） */
export interface TeamItem {
  id: string
  tenantId: string
  organizationId: string
  parentTeamId?: string | null
  teamCode: string
  teamName: string
  materializedPath?: string
  depth?: number
  status: string
  version: number
  createdAt?: string | null
  updatedAt?: string | null
}

/** GET /admin/v1/teams/{teamId}/roles 持久化团队角色列表项（DEF-178） */
export interface TeamRoleItem {
  id: string
  tenantId: string
  teamId: string
  roleCode: string
  roleName: string
  description?: string | null
  status: string
  version: number
  createdAt?: string | null
  updatedAt?: string | null
}

/** POST /admin/v1/teams 请求体 */
export interface CreateTeamRequest {
  organizationId: string
  parentTeamId?: string | null
  teamCode: string
  teamName: string
}

/** POST /admin/v1/teams/{teamId}/move 请求体 */
export interface MoveTeamRequest {
  newParentTeamId?: string | null
  version: number
}

/** POST /admin/v1/teams/{teamId}/roles 请求体 */
export interface CreateTeamRoleRequest {
  roleCode: string
  roleName: string
  description?: string | null
}

/** PUT /admin/v1/team-roles/{teamRoleId}/permissions 请求体 */
export interface ReplacePermissionSetCommand {
  version: number
  permissionIds: string[]
}

/** PUT /admin/v1/team-roles/{teamRoleId}/permissions 响应 */
export interface PermissionVersionResult {
  bindingVersion: number
  permissionVersion: number
}

export interface DepartmentNode {
  id: string
  tenantId: string
  parentId?: string | null
  leaderUserId?: string | null
  code: string
  name: string
  sortOrder: number
  status: string
  version?: number
  children: DepartmentNode[]
}

export interface DepartmentMember {
  assignmentId?: string | null
  userId: string
  username: string
  realName?: string | null
  email?: string | null
  phone?: string | null
  positionId?: string | null
  positionName?: string | null
  assignmentType?: 'PRIMARY' | 'SECONDARY' | 'TEMPORARY' | string
  isPrimary?: boolean
  effectiveFrom?: string | null
  effectiveTo?: string | null
  status: string
}

export interface UpdateOrganizationRequest {
  name: string
  orgCode?: string
  orgName?: string
  parentId?: string | null
  leaderUserId?: string | null
  version?: number
  sortOrder?: number
}

export interface OrganizationDetail {
  id: string
  tenantId: string
  parentId?: string | null
  code: string
  name: string
  sortOrder: number
  status: string
  createdAt: string
  updatedAt?: string | null
}

export interface PositionItem {
  id: string
  tenantId: string
  code: string
  name: string
  organizationId?: string | null
  description?: string | null
  sortOrder: number
  status: string
  version?: number
  createdAt: string
  updatedAt?: string | null
}

export interface CreatePositionRequest {
  code: string
  name: string
  organizationId?: string | null
  description?: string | null
  sortOrder?: number
}

export interface UpdatePositionRequest {
  code?: string
  name: string
  organizationId?: string | null
  description?: string | null
  sortOrder?: number
  version?: number
}
