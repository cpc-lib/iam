import http from '@/api/client/http'

export type MenuScope = 'PLATFORM_ONLY' | 'TENANT_ASSIGNABLE' | 'SHARED'
export type EntitlementMode = 'PACKAGE' | 'CUSTOM'

export interface PlatformMenuTreeNode {
  id: string
  parentId?: string | null
  menuKey: string
  menuType: string
  menuScope: MenuScope
  title: string
  path?: string | null
  icon?: string | null
  sortOrder: number
  permissionCode?: string | null
  status: string
  visible: boolean
  children: PlatformMenuTreeNode[]
}

export interface PlatformMenuItem {
  id: string
  parentId?: string | null
  menuKey: string
  menuType: string
  menuScope: MenuScope
  title: string
  path?: string | null
  icon?: string | null
  sortOrder: number
  permissionCode?: string | null
  status: string
  visible: boolean
  version: number
}

export interface CreatePlatformMenuPayload {
  parentId?: string
  menuKey: string
  menuType: string
  menuScope: MenuScope
  title: string
  path?: string
  component?: string
  icon?: string
  sortOrder?: number
  permissionCode?: string
  permissionCodesJson?: string
  visible?: boolean
}

export interface TenantPackageItem {
  id: string
  packageCode: string
  packageName: string
  description?: string | null
  defaultMaxUsers: number
  defaultMaxStorageBytes: number
  status: 'ACTIVE' | 'DISABLED' | string
  version: number
  platformMenuIds: string[]
  boundTenantCount: number
  createdAt?: string
  updatedAt?: string
}

export interface CreateTenantPackagePayload {
  packageCode: string
  packageName: string
  description?: string
  defaultMaxUsers?: number
  defaultMaxStorageBytes?: number
  platformMenuIds: string[]
}

export interface UpdateTenantPackagePayload {
  version: number
  packageName: string
  description?: string
  defaultMaxUsers?: number
  defaultMaxStorageBytes?: number
  status?: 'ACTIVE' | 'DISABLED'
  platformMenuIds: string[]
}

export interface TenantMenuEntitlementView {
  tenantId: string
  tenantCode: string
  tenantName: string
  packageId?: string | null
  entitlementMode: EntitlementMode
  entitlementVersion: number
  assignableMenuTree: PlatformMenuTreeNode[]
  entitledPlatformMenuIds: string[]
  tenantAdminPlatformMenuIds: string[]
}

export interface AssignTenantMenusPayload {
  entitlementVersion: number
  entitlementMode: EntitlementMode
  packageId?: string
  platformMenuIds?: string[]
  syncTenantAdminMenus?: boolean
  reason?: string
}

export interface AssignTenantMenusResponse {
  tenantId: string
  entitlementMode: EntitlementMode
  packageId?: string | null
  entitlementVersion: number
  effectiveMenuCount: number
  addedMenuIds: string[]
  removedMenuIds: string[]
  prunedRoleMenuCount: number
  prunedApiPermissionCount: number
  tenantAdminSynced: boolean
}

export interface SyncTenantPackagePayload {
  dryRun: boolean
  syncTenantAdminMenus?: boolean
  reason?: string
}

export interface SyncTenantPackageDetail {
  tenantId: string
  tenantCode: string
  addedCount: number
  removedCount: number
  prunedRoleMenuCount: number
  prunedApiPermissionCount: number
  status: string
}

export interface SyncTenantPackageResponse {
  packageId: string
  packageCode: string
  dryRun: boolean
  boundTenantCount: number
  affectedTenantCount: number
  syncedTenantCount: number
  unchangedTenantCount: number
  totalAddedCount: number
  totalRemovedCount: number
  totalPrunedRoleMenuCount: number
  totalPrunedApiPermissionCount: number
  details: SyncTenantPackageDetail[]
}

export interface TenantPolicyConfig {
  minPasswordLength: number
  requirePasswordComplexity: boolean
  maxLoginFailures: number
  lockoutMinutes: number
  sessionTtlMinutes: number
  mfaRequired: boolean
  allowedIpCidrs?: string | null
  brandName?: string | null
  brandLogoUrl?: string | null
  version: number
}

export interface TenantQuotaConfig {
  maxUsers: number
  maxRoles: number
  maxStorageBytes: number
  rateLimitRps: number
  version: number
}

export interface TenantGovernanceConfigView {
  tenantId: string
  tenantCode: string
  tenantName: string
  policy: TenantPolicyConfig
  quota: TenantQuotaConfig
  usedUsers: number
  usedRoles: number
}

export interface UpdateTenantGovernanceConfigPayload {
  minPasswordLength?: number
  requirePasswordComplexity?: boolean
  maxLoginFailures?: number
  lockoutMinutes?: number
  sessionTtlMinutes?: number
  mfaRequired?: boolean
  allowedIpCidrs?: string
  brandName?: string
  brandLogoUrl?: string
  maxUsers?: number
  maxRoles?: number
  maxStorageBytes?: number
  rateLimitRps?: number
}

export async function getPlatformMenuCatalogTree(params?: {
  scope?: MenuScope
  status?: string
}): Promise<PlatformMenuTreeNode[]> {
  const { data } = await http.get<PlatformMenuTreeNode[]>('/admin/v1/platform/menu-catalog/tree', {
    params,
  })
  return data ?? []
}

export async function createPlatformMenu(
  payload: CreatePlatformMenuPayload,
): Promise<PlatformMenuItem> {
  const { data } = await http.post<PlatformMenuItem>('/admin/v1/platform/menu-catalog', payload)
  return data
}

export async function listTenantPackages(): Promise<TenantPackageItem[]> {
  const { data } = await http.get<TenantPackageItem[]>('/admin/v1/platform/tenant-packages')
  return data ?? []
}

export async function createTenantPackage(
  payload: CreateTenantPackagePayload,
): Promise<TenantPackageItem> {
  const { data } = await http.post<TenantPackageItem>('/admin/v1/platform/tenant-packages', payload)
  return data
}

export async function updateTenantPackage(
  packageId: string,
  payload: UpdateTenantPackagePayload,
): Promise<TenantPackageItem> {
  const { data } = await http.put<TenantPackageItem>(
    `/admin/v1/platform/tenant-packages/${packageId}`,
    payload,
  )
  return data
}

export async function getTenantMenuEntitlement(
  tenantId: string,
): Promise<TenantMenuEntitlementView> {
  const { data } = await http.get<TenantMenuEntitlementView>(
    `/admin/v1/platform/tenants/${tenantId}/menus`,
  )
  return data
}

export async function assignTenantMenus(
  tenantId: string,
  payload: AssignTenantMenusPayload,
): Promise<AssignTenantMenusResponse> {
  const { data } = await http.put<AssignTenantMenusResponse>(
    `/admin/v1/platform/tenants/${tenantId}/menus`,
    payload,
  )
  return data
}

export async function syncTenantPackage(
  packageId: string,
  payload: SyncTenantPackagePayload,
): Promise<SyncTenantPackageResponse> {
  const { data } = await http.post<SyncTenantPackageResponse>(
    `/admin/v1/platform/tenant-packages/${packageId}/sync`,
    payload,
  )
  return data
}

export async function getTenantGovernanceConfig(
  tenantId: string,
): Promise<TenantGovernanceConfigView> {
  const { data } = await http.get<TenantGovernanceConfigView>(
    `/admin/v1/platform/tenants/${tenantId}/governance-config`,
  )
  return data
}

export async function updateTenantGovernanceConfig(
  tenantId: string,
  payload: UpdateTenantGovernanceConfigPayload,
): Promise<TenantGovernanceConfigView> {
  const { data } = await http.put<TenantGovernanceConfigView>(
    `/admin/v1/platform/tenants/${tenantId}/governance-config`,
    payload,
  )
  return data
}

export interface TenantOffboardingJob {
  id: string
  tenantId: string
  status: 'COOLING_DOWN' | 'ERASED' | 'CANCELLED' | string
  reason: string
  coolingDays: number
  coolingEndsAt: string
  exportSnapshotJson?: string | null
  requestedBy: string
  erasedBy?: string | null
  version: number
  createdAt: string
  updatedAt: string
}

export async function getTenantOffboarding(tenantId: string): Promise<TenantOffboardingJob | null> {
  const { data } = await http.get<TenantOffboardingJob | null>(
    `/admin/v1/platform/tenants/${tenantId}/offboarding`,
  )
  return data ?? null
}

export async function initiateTenantOffboarding(
  tenantId: string,
  payload: { coolingDays?: number; reason: string },
): Promise<TenantOffboardingJob> {
  const { data } = await http.post<TenantOffboardingJob>(
    `/admin/v1/platform/tenants/${tenantId}/offboarding`,
    payload,
  )
  return data
}

export async function cancelTenantOffboarding(
  tenantId: string,
  reason?: string,
): Promise<TenantOffboardingJob> {
  const { data } = await http.post<TenantOffboardingJob>(
    `/admin/v1/platform/tenants/${tenantId}/offboarding/cancel`,
    { reason: reason ?? '' },
  )
  return data
}

export async function finalizeTenantOffboarding(
  tenantId: string,
  payload: { confirmTenantCode: string; reason?: string },
): Promise<TenantOffboardingJob> {
  const { data } = await http.post<TenantOffboardingJob>(
    `/admin/v1/platform/tenants/${tenantId}/offboarding/finalize`,
    payload,
  )
  return data
}
