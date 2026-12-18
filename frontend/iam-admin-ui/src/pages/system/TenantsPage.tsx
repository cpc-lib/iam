import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  ApartmentOutlined,
  AppstoreOutlined,
  CheckCircleOutlined,
  DeleteOutlined,
  EditOutlined,
  MenuOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  SettingOutlined,
  StopOutlined,
  SyncOutlined,
  TeamOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Checkbox,
  Descriptions,
  Divider,
  Drawer,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Progress,
  Radio,
  Select,
  Space,
  Spin,
  Switch,
  Table,
  Tag,
  Tooltip,
  Tree,
  Typography,
} from 'antd'
import type { TableColumnsType, TreeDataNode, TreeProps } from 'antd'
import { useNavigate } from 'react-router-dom'
import { resolveErrorMessage } from '@/api/client/errors'
import {
  assignTenantMenus,
  cancelTenantOffboarding,
  createTenantPackage,
  finalizeTenantOffboarding,
  getPlatformMenuCatalogTree,
  getTenantGovernanceConfig,
  getTenantMenuEntitlement,
  getTenantOffboarding,
  initiateTenantOffboarding,
  listTenantPackages,
  syncTenantPackage,
  updateTenantGovernanceConfig,
  updateTenantPackage,
} from '@/api/system/platformGovernance'
import type {
  EntitlementMode,
  PlatformMenuTreeNode,
  SyncTenantPackageDetail,
  SyncTenantPackageResponse,
  TenantGovernanceConfigView,
  TenantMenuEntitlementView,
  TenantOffboardingJob,
  TenantPackageItem,
} from '@/api/system/platformGovernance'
import {
  disableTenant,
  enableTenant,
  getTenants,
  updateTenant,
} from '@/api/system/tenants'
import type { TenantItem } from '@/api/system/tenants'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { useAuthStore } from '@/stores/auth'
import { dayjs } from '@/utils/dayjs'

const { Text } = Typography
const BYTES_PER_GB = 1024 * 1024 * 1024

const STATUS_TAG_MAP: Record<string, { color: string; label: string }> = {
  ACTIVE: { color: 'green', label: '正常' },
  DISABLED: { color: 'red', label: '已停用' },
  INITIALIZING: { color: 'blue', label: '初始化中' },
  SUSPENDED: { color: 'orange', label: '已冻结' },
}

const PACKAGE_STATUS_TAG_MAP: Record<string, { color: string; label: string }> = {
  ACTIVE: { color: 'green', label: '生效中' },
  DISABLED: { color: 'default', label: '已停用' },
}

interface FilterFormValues {
  keyword?: string
  status?: string
}

interface EditFormValues {
  tenantName: string
}

interface PackageFormValues {
  packageCode: string
  packageName: string
  description?: string
  defaultMaxUsers: number
  status?: 'ACTIVE' | 'DISABLED'
}

interface GovernanceConfigFormValues {
  minPasswordLength: number
  requirePasswordComplexity: boolean
  maxLoginFailures: number
  lockoutMinutes: number
  sessionTtlMinutes: number
  mfaRequired: boolean
  allowedIpCidrs?: string
  brandName?: string
  maxUsers: number
  maxRoles: number
  maxStorageGb: number
  rateLimitRps: number
}

function collectAllMenuIds(nodes: PlatformMenuTreeNode[]): string[] {
  const result: string[] = []
  const walk = (items: PlatformMenuTreeNode[]) => {
    for (const item of items) {
      result.push(item.id)
      if (item.children.length > 0) {
        walk(item.children)
      }
    }
  }
  walk(nodes)
  return result
}

function buildParentMap(nodes: PlatformMenuTreeNode[]): Map<string, string | null> {
  const map = new Map<string, string | null>()
  const walk = (items: PlatformMenuTreeNode[], parentId: string | null) => {
    for (const item of items) {
      map.set(item.id, parentId)
      if (item.children.length > 0) {
        walk(item.children, item.id)
      }
    }
  }
  walk(nodes, null)
  return map
}

function expandWithAncestors(
  selectedIds: string[],
  parentMap: Map<string, string | null>,
): string[] {
  const effective = new Set<string>()
  for (const id of selectedIds) {
    let cursor: string | null | undefined = id
    let guard = 0
    while (cursor && guard++ < 16) {
      if (!effective.add(cursor)) break
      cursor = parentMap.get(cursor)
    }
  }
  return Array.from(effective)
}

function toLeafCheckedKeys(nodes: PlatformMenuTreeNode[], entitledSet: Set<string>): string[] {
  const checked: string[] = []
  const walk = (item: PlatformMenuTreeNode): boolean => {
    if (item.children.length === 0) {
      const hit = entitledSet.has(item.id)
      if (hit) checked.push(item.id)
      return hit
    }
    let allChildrenEntitled = true
    for (const child of item.children) {
      if (!walk(child)) {
        allChildrenEntitled = false
      }
    }
    if (entitledSet.has(item.id) && allChildrenEntitled) {
      checked.push(item.id)
      return true
    }
    return false
  }
  for (const root of nodes) {
    walk(root)
  }
  return checked
}

function filterMenuTree(
  nodes: PlatformMenuTreeNode[],
  keyword: string,
): PlatformMenuTreeNode[] {
  const normalized = keyword.trim().toLowerCase()
  if (!normalized) return nodes
  const result: PlatformMenuTreeNode[] = []
  for (const node of nodes) {
    const filteredChildren = filterMenuTree(node.children, normalized)
    const selfMatches =
      node.title.toLowerCase().includes(normalized) ||
      node.menuKey.toLowerCase().includes(normalized)
    if (selfMatches || filteredChildren.length > 0) {
      result.push({
        ...node,
        children: filteredChildren,
      })
    }
  }
  return result
}

function toAntdTreeData(nodes: PlatformMenuTreeNode[]): TreeDataNode[] {
  return nodes.map((node) => ({
    key: node.id,
    title: (
      <Space size={6}>
        <span>{node.title}</span>
        <Tag bordered={false} className="font-mono text-[11px] m-0">
          {node.menuKey}
        </Tag>
        {node.menuType === 'BUTTON' && (
          <Tag color="purple" bordered={false} className="text-[11px] m-0">
            按钮
          </Tag>
        )}
      </Space>
    ),
    children: node.children.length > 0 ? toAntdTreeData(node.children) : undefined,
  }))
}

export default function TenantsPage() {
  const { message } = App.useApp()
  const navigate = useNavigate()
  const { hasOperation } = usePageSchema('tenant-management')
  const currentTenantId = useAuthStore((s) => s.user?.tenantId)

  const [tenants, setTenants] = useState<TenantItem[]>([])
  const [loading, setLoading] = useState(false)
  const [filterForm] = Form.useForm<FilterFormValues>()

  // 编辑租户抽屉
  const [editModalVisible, setEditModalVisible] = useState(false)
  const [editingTenant, setEditingTenant] = useState<TenantItem | null>(null)
  const [editSubmitting, setEditSubmitting] = useState(false)
  const [editForm] = Form.useForm<EditFormValues>()

  // SPEC 48: 分配租户菜单与套餐抽屉
  const [assignDrawerOpen, setAssignDrawerOpen] = useState(false)
  const [assignLoading, setAssignLoading] = useState(false)
  const [assignSubmitting, setAssignSubmitting] = useState(false)
  const [assignTarget, setAssignTarget] = useState<TenantItem | null>(null)
  const [entitlementView, setEntitlementView] = useState<TenantMenuEntitlementView | null>(null)
  const [packages, setPackages] = useState<TenantPackageItem[]>([])
  const [entitlementMode, setEntitlementMode] = useState<EntitlementMode>('CUSTOM')
  const [selectedPackageId, setSelectedPackageId] = useState<string | undefined>(undefined)
  const [checkedMenuKeys, setCheckedMenuKeys] = useState<string[]>([])
  const [syncTenantAdminMenus, setSyncTenantAdminMenus] = useState(true)
  const [assignReason, setAssignReason] = useState('')
  const [menuSearchKeyword, setMenuSearchKeyword] = useState('')

  // SPEC 48: 租户菜单套餐管理抽屉 & Phase 2 批量同步预览弹窗
  const [packageDrawerOpen, setPackageDrawerOpen] = useState(false)
  const [packageLoading, setPackageLoading] = useState(false)
  const [packageCatalogTree, setPackageCatalogTree] = useState<PlatformMenuTreeNode[]>([])
  const [packageFormOpen, setPackageFormOpen] = useState(false)
  const [editingPackage, setEditingPackage] = useState<TenantPackageItem | null>(null)
  const [packageCheckedMenuKeys, setPackageCheckedMenuKeys] = useState<string[]>([])
  const [packageSubmitting, setPackageSubmitting] = useState(false)
  const [packageForm] = Form.useForm<PackageFormValues>()
  const [syncModalOpen, setSyncModalOpen] = useState(false)
  const [syncTargetPkg, setSyncTargetPkg] = useState<TenantPackageItem | null>(null)
  const [syncPreview, setSyncPreview] = useState<SyncTenantPackageResponse | null>(null)
  const [syncLoading, setSyncLoading] = useState(false)
  const [syncReason, setSyncReason] = useState('')

  // DEF-172: 租户安全策略与硬配额治理抽屉
  const [configDrawerOpen, setConfigDrawerOpen] = useState(false)
  const [configLoading, setConfigLoading] = useState(false)
  const [configSubmitting, setConfigSubmitting] = useState(false)
  const [configTarget, setConfigTarget] = useState<TenantItem | null>(null)
  const [governanceConfig, setGovernanceConfig] = useState<TenantGovernanceConfigView | null>(null)
  const [configForm] = Form.useForm<GovernanceConfigFormValues>()

  // DEF-172 ③: 租户解约与合规擦除抽屉
  const [offboardDrawerOpen, setOffboardDrawerOpen] = useState(false)
  const [offboardLoading, setOffboardLoading] = useState(false)
  const [offboardSubmitting, setOffboardSubmitting] = useState(false)
  const [offboardTarget, setOffboardTarget] = useState<TenantItem | null>(null)
  const [offboardJob, setOffboardJob] = useState<TenantOffboardingJob | null>(null)
  const [offboardCoolingDays, setOffboardCoolingDays] = useState(14)
  const [offboardReason, setOffboardReason] = useState('')
  const [offboardConfirmCode, setOffboardConfirmCode] = useState('')

  // 加载租户列表
  const loadTenants = useCallback(async () => {
    setLoading(true)
    try {
      const filters = filterForm.getFieldsValue()
      const data = await getTenants({
        keyword: filters.keyword?.trim() || undefined,
        status: filters.status || undefined,
      })
      setTenants(data)
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }, [filterForm, message])

  useEffect(() => {
    loadTenants()
  }, [loadTenants])

  // 打开编辑弹窗
  const handleOpenEdit = (record: TenantItem) => {
    setEditingTenant(record)
    editForm.setFieldsValue({
      tenantName: record.tenantName,
    })
    setEditModalVisible(true)
  }

  // 提交编辑
  const handleSaveEdit = async () => {
    try {
      const values = await editForm.validateFields()
      if (!editingTenant) return
      setEditSubmitting(true)
      await updateTenant(editingTenant.id, values.tenantName)
      message.success(`租户【${editingTenant.tenantCode}】信息修改成功`)
      setEditModalVisible(false)
      loadTenants()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setEditSubmitting(false)
    }
  }

  // 切换启用/停用
  const handleToggleStatus = async (record: TenantItem) => {
    if (currentTenantId && record.id === currentTenantId) {
      message.warning('不可停用当前正在登录操作的租户')
      return
    }
    const isEnabling = record.status !== 'ACTIVE'
    try {
      if (isEnabling) {
        await enableTenant(record.id)
        message.success(`租户【${record.tenantName}】已启用`)
      } else {
        await disableTenant(record.id)
        message.success(`租户【${record.tenantName}】已停用`)
      }
      loadTenants()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  // 打开「分配租户菜单与套餐」抽屉（SPEC 48）
  const handleOpenAssignMenus = async (record: TenantItem) => {
    setAssignTarget(record)
    setAssignDrawerOpen(true)
    setAssignLoading(true)
    setAssignReason('')
    setMenuSearchKeyword('')
    setSyncTenantAdminMenus(true)
    try {
      const [view, pkgList] = await Promise.all([
        getTenantMenuEntitlement(record.id),
        listTenantPackages(),
      ])
      setEntitlementView(view)
      setPackages(pkgList)
      setEntitlementMode(view.entitlementMode)
      setSelectedPackageId(view.packageId ?? undefined)
      const initialSet = new Set(view.entitledPlatformMenuIds)
      setCheckedMenuKeys(toLeafCheckedKeys(view.assignableMenuTree, initialSet))
    } catch (err) {
      message.error(resolveErrorMessage(err))
      setAssignDrawerOpen(false)
    } finally {
      setAssignLoading(false)
    }
  }

  const assignableParentMap = useMemo(
    () => buildParentMap(entitlementView?.assignableMenuTree ?? []),
    [entitlementView],
  )

  const assignableAllIds = useMemo(
    () => collectAllMenuIds(entitlementView?.assignableMenuTree ?? []),
    [entitlementView],
  )

  const effectiveDesiredMenuIds = useMemo(() => {
    if (!entitlementView) return []
    if (entitlementMode === 'PACKAGE') {
      const pkg = packages.find((p) => p.id === selectedPackageId)
      return expandWithAncestors(pkg?.platformMenuIds ?? [], assignableParentMap)
    }
    return expandWithAncestors(checkedMenuKeys, assignableParentMap)
  }, [assignableParentMap, checkedMenuKeys, entitlementMode, entitlementView, packages, selectedPackageId])

  const entitlementDiff = useMemo(() => {
    const beforeSet = new Set(entitlementView?.entitledPlatformMenuIds ?? [])
    const afterSet = new Set(effectiveDesiredMenuIds)
    const added = effectiveDesiredMenuIds.filter((id) => !beforeSet.has(id))
    const removed = Array.from(beforeSet).filter((id) => !afterSet.has(id))
    return { added, removed }
  }, [effectiveDesiredMenuIds, entitlementView])

  const filteredAssignableTreeData = useMemo(() => {
    const source = entitlementView?.assignableMenuTree ?? []
    return toAntdTreeData(filterMenuTree(source, menuSearchKeyword))
  }, [entitlementView, menuSearchKeyword])

  const handleAssignTreeCheck: TreeProps['onCheck'] = (checked) => {
    const keys = Array.isArray(checked) ? checked : checked.checked
    setCheckedMenuKeys(keys.map(String))
  }

  const handleSubmitAssignMenus = async () => {
    if (!assignTarget || !entitlementView) return
    if (entitlementMode === 'PACKAGE' && !selectedPackageId) {
      message.warning('请选择目标租户套餐')
      return
    }
    if (entitlementDiff.removed.length > 0 && !assignReason.trim()) {
      message.warning('本次操作将回收租户既有菜单，请填写变更原因')
      return
    }
    setAssignSubmitting(true)
    try {
      const res = await assignTenantMenus(assignTarget.id, {
        entitlementVersion: entitlementView.entitlementVersion,
        entitlementMode,
        packageId: entitlementMode === 'PACKAGE' ? selectedPackageId : undefined,
        platformMenuIds: entitlementMode === 'CUSTOM' ? effectiveDesiredMenuIds : undefined,
        syncTenantAdminMenus,
        reason: assignReason.trim() || undefined,
      })
      message.success(
        `租户【${assignTarget.tenantName}】菜单分配成功：生效 ${res.effectiveMenuCount} 项（新增 +${res.addedMenuIds.length}，回收 -${res.removedMenuIds.length}，裁剪角色菜单 ${res.prunedRoleMenuCount} 条，裁剪 API 权限 ${res.prunedApiPermissionCount} 条）`,
      )
      setAssignDrawerOpen(false)
      loadTenants()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setAssignSubmitting(false)
    }
  }

  // 打开「菜单套餐管理」抽屉（SPEC 48）
  const loadPackagesAndCatalog = useCallback(async () => {
    setPackageLoading(true)
    try {
      const [pkgList, tree] = await Promise.all([
        listTenantPackages(),
        getPlatformMenuCatalogTree({ scope: 'TENANT_ASSIGNABLE' }),
      ])
      setPackages(pkgList)
      setPackageCatalogTree(tree)
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setPackageLoading(false)
    }
  }, [message])

  const handleOpenPackageManager = () => {
    setPackageDrawerOpen(true)
    setPackageFormOpen(false)
    setEditingPackage(null)
    loadPackagesAndCatalog()
  }

  const packageParentMap = useMemo(
    () => buildParentMap(packageCatalogTree),
    [packageCatalogTree],
  )

  const packageTreeData = useMemo(
    () => toAntdTreeData(packageCatalogTree),
    [packageCatalogTree],
  )

  const handleOpenCreatePackage = () => {
    setEditingPackage(null)
    packageForm.resetFields()
    packageForm.setFieldsValue({ defaultMaxUsers: 50, status: 'ACTIVE' })
    setPackageCheckedMenuKeys([])
    setPackageFormOpen(true)
  }

  const handleOpenEditPackage = (pkg: TenantPackageItem) => {
    setEditingPackage(pkg)
    packageForm.setFieldsValue({
      packageCode: pkg.packageCode,
      packageName: pkg.packageName,
      description: pkg.description ?? undefined,
      defaultMaxUsers: pkg.defaultMaxUsers,
      status: pkg.status === 'DISABLED' ? 'DISABLED' : 'ACTIVE',
    })
    setPackageCheckedMenuKeys(toLeafCheckedKeys(packageCatalogTree, new Set(pkg.platformMenuIds)))
    setPackageFormOpen(true)
  }

  const handleSavePackage = async () => {
    try {
      const values = await packageForm.validateFields()
      const menuIds = expandWithAncestors(packageCheckedMenuKeys, packageParentMap)
      setPackageSubmitting(true)
      if (editingPackage) {
        await updateTenantPackage(editingPackage.id, {
          version: editingPackage.version,
          packageName: values.packageName.trim(),
          description: values.description?.trim() || undefined,
          defaultMaxUsers: values.defaultMaxUsers,
          status: values.status,
          platformMenuIds: menuIds,
        })
        message.success(`套餐【${values.packageName}】已更新`)
      } else {
        await createTenantPackage({
          packageCode: values.packageCode.trim().toUpperCase(),
          packageName: values.packageName.trim(),
          description: values.description?.trim() || undefined,
          defaultMaxUsers: values.defaultMaxUsers,
          platformMenuIds: menuIds,
        })
        message.success(`套餐【${values.packageName}】创建成功`)
      }
      setPackageFormOpen(false)
      await loadPackagesAndCatalog()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setPackageSubmitting(false)
    }
  }

  // SPEC 48 Phase 2: 套餐批量同步预览与执行
  const handlePreviewPackageSync = async (pkg: TenantPackageItem) => {
    setSyncTargetPkg(pkg)
    setSyncPreview(null)
    setSyncReason(`同步最新套餐 ${pkg.packageCode} 菜单配置`)
    setSyncModalOpen(true)
    setSyncLoading(true)
    try {
      const preview = await syncTenantPackage(pkg.id, {
        dryRun: true,
        syncTenantAdminMenus: true,
      })
      setSyncPreview(preview)
    } catch (err) {
      message.error(resolveErrorMessage(err))
      setSyncModalOpen(false)
    } finally {
      setSyncLoading(false)
    }
  }

  const handleExecutePackageSync = async () => {
    if (!syncTargetPkg) return
    setSyncLoading(true)
    try {
      const result = await syncTenantPackage(syncTargetPkg.id, {
        dryRun: false,
        syncTenantAdminMenus: true,
        reason: syncReason.trim() || undefined,
      })
      message.success(
        `套餐【${syncTargetPkg.packageName}】同步完成：成功同步 ${result.syncedTenantCount} 个租户（无变更 ${result.unchangedTenantCount} 个，裁剪角色菜单 ${result.totalPrunedRoleMenuCount} 条，裁剪 API 权限 ${result.totalPrunedApiPermissionCount} 条）`,
      )
      setSyncModalOpen(false)
      await loadPackagesAndCatalog()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setSyncLoading(false)
    }
  }

  // DEF-172: 打开「租户安全策略与硬配额」抽屉
  const handleOpenGovernanceConfig = async (record: TenantItem) => {
    setConfigTarget(record)
    setGovernanceConfig(null)
    setConfigDrawerOpen(true)
    setConfigLoading(true)
    try {
      const cfg = await getTenantGovernanceConfig(record.id)
      setGovernanceConfig(cfg)
      configForm.setFieldsValue({
        minPasswordLength: cfg.policy.minPasswordLength,
        requirePasswordComplexity: cfg.policy.requirePasswordComplexity,
        maxLoginFailures: cfg.policy.maxLoginFailures,
        lockoutMinutes: cfg.policy.lockoutMinutes,
        sessionTtlMinutes: cfg.policy.sessionTtlMinutes,
        mfaRequired: cfg.policy.mfaRequired,
        allowedIpCidrs: cfg.policy.allowedIpCidrs ?? undefined,
        brandName: cfg.policy.brandName ?? undefined,
        maxUsers: cfg.quota.maxUsers,
        maxRoles: cfg.quota.maxRoles,
        maxStorageGb: Math.max(1, Math.round(cfg.quota.maxStorageBytes / BYTES_PER_GB)),
        rateLimitRps: cfg.quota.rateLimitRps,
      })
    } catch (err) {
      message.error(resolveErrorMessage(err))
      setConfigDrawerOpen(false)
    } finally {
      setConfigLoading(false)
    }
  }

  const handleSaveGovernanceConfig = async () => {
    if (!configTarget) return
    try {
      const values = await configForm.validateFields()
      setConfigSubmitting(true)
      const updated = await updateTenantGovernanceConfig(configTarget.id, {
        minPasswordLength: values.minPasswordLength,
        requirePasswordComplexity: values.requirePasswordComplexity,
        maxLoginFailures: values.maxLoginFailures,
        lockoutMinutes: values.lockoutMinutes,
        sessionTtlMinutes: values.sessionTtlMinutes,
        mfaRequired: values.mfaRequired,
        allowedIpCidrs: values.allowedIpCidrs?.trim() || undefined,
        brandName: values.brandName?.trim() || undefined,
        maxUsers: values.maxUsers,
        maxRoles: values.maxRoles,
        maxStorageBytes: Math.max(1, values.maxStorageGb) * BYTES_PER_GB,
        rateLimitRps: values.rateLimitRps,
      })
      setGovernanceConfig(updated)
      message.success(`租户【${configTarget.tenantName}】安全基线与配额已保存`)
      setConfigDrawerOpen(false)
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setConfigSubmitting(false)
    }
  }

  // DEF-172 ③: 租户解约与擦除状态机操作
  const handleOpenOffboarding = async (record: TenantItem) => {
    setOffboardTarget(record)
    setOffboardJob(null)
    setOffboardReason('')
    setOffboardConfirmCode('')
    setOffboardCoolingDays(14)
    setOffboardDrawerOpen(true)
    setOffboardLoading(true)
    try {
      const job = await getTenantOffboarding(record.id)
      setOffboardJob(job)
    } catch (err) {
      message.error(resolveErrorMessage(err))
      setOffboardDrawerOpen(false)
    } finally {
      setOffboardLoading(false)
    }
  }

  const handleInitiateOffboarding = async () => {
    if (!offboardTarget) return
    if (!offboardReason.trim()) {
      message.warning('请填写租户解约原因')
      return
    }
    setOffboardSubmitting(true)
    try {
      const job = await initiateTenantOffboarding(offboardTarget.id, {
        coolingDays: offboardCoolingDays,
        reason: offboardReason.trim(),
      })
      setOffboardJob(job)
      message.success(`租户【${offboardTarget.tenantName}】已冻结并进入解约冷静期`)
      loadTenants()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setOffboardSubmitting(false)
    }
  }

  const handleCancelOffboarding = async () => {
    if (!offboardTarget) return
    setOffboardSubmitting(true)
    try {
      const job = await cancelTenantOffboarding(offboardTarget.id, offboardReason.trim() || '管理员取消解约')
      setOffboardJob(job)
      message.success(`已取消租户【${offboardTarget.tenantName}】的解约任务`)
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setOffboardSubmitting(false)
    }
  }

  const handleFinalizeOffboarding = async () => {
    if (!offboardTarget) return
    if (offboardConfirmCode.trim() !== offboardTarget.tenantCode) {
      message.warning(`请准确输入租户编码「${offboardTarget.tenantCode}」以确认最终擦除`)
      return
    }
    setOffboardSubmitting(true)
    try {
      const job = await finalizeTenantOffboarding(offboardTarget.id, {
        confirmTenantCode: offboardConfirmCode.trim(),
        reason: offboardReason.trim() || '冷静期结束执行合规擦除',
      })
      setOffboardJob(job)
      message.success(`租户【${offboardTarget.tenantName}】已完成最终解约擦除`)
      loadTenants()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setOffboardSubmitting(false)
    }
  }

  const canManageTenantGovernance = hasOperation('tenant:update')

  const columns: TableColumnsType<TenantItem> = [
    {
      title: '租户 ID',
      dataIndex: 'id',
      key: 'id',
      width: 140,
      render: (val: string) => (
        <Text copyable={{ text: val }} className="font-mono text-xs">
          {val}
        </Text>
      ),
    },
    {
      title: '租户编码',
      dataIndex: 'tenantCode',
      key: 'tenantCode',
      width: 150,
      render: (val: string) => <Tag color="blue" className="font-mono">{val}</Tag>,
    },
    {
      title: '租户名称',
      dataIndex: 'tenantName',
      key: 'tenantName',
      render: (val: string, record) => (
        <Space direction="horizontal" size="small">
          <Text strong>{val}</Text>
          {currentTenantId && record.id === currentTenantId && (
            <Tag color="gold" bordered={false}>
              当前租户
            </Tag>
          )}
        </Space>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 96,
      render: (val: string) => {
        const meta = STATUS_TAG_MAP[val] ?? { color: 'default', label: val }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '版本号',
      dataIndex: 'version',
      key: 'version',
      width: 80,
      align: 'center',
      render: (val: number) => <span className="font-mono text-xs text-gray-500">v{val}</span>,
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 170,
      render: (val: string) => (val ? dayjs(val).format('YYYY-MM-DD HH:mm:ss') : '-'),
    },
    {
      title: '操作',
      key: 'action',
      width: 410,
      render: (_, record) => {
        const isCurrentTenant = Boolean(currentTenantId && record.id === currentTenantId)
        const isSuspendedOrDisabled = record.status !== 'ACTIVE'
        const canEdit = hasOperation('tenant:update')
        const canEnable = hasOperation('tenant:enable')
        const canDisable = hasOperation('tenant:disable')
        return (
          <Space size="small" wrap>
            {canEdit && (
              <Button
                type="link"
                size="small"
                icon={<EditOutlined />}
                onClick={() => handleOpenEdit(record)}
              >
                编辑
              </Button>
            )}

            {canEdit &&
              (isCurrentTenant ? (
                <Tooltip title="平台根租户受系统保护，不可变更菜单授权上限">
                  <Button type="link" size="small" disabled icon={<MenuOutlined />}>
                    分配菜单
                  </Button>
                </Tooltip>
              ) : (
                <Button
                  type="link"
                  size="small"
                  icon={<MenuOutlined />}
                  onClick={() => handleOpenAssignMenus(record)}
                >
                  分配菜单
                </Button>
              ))}

            {canEdit && (
              <Button
                type="link"
                size="small"
                icon={<SettingOutlined />}
                onClick={() => handleOpenGovernanceConfig(record)}
              >
                安全与配额
              </Button>
            )}

            {canDisable && !isCurrentTenant && (
              <Button
                type="link"
                size="small"
                danger
                icon={<DeleteOutlined />}
                onClick={() => handleOpenOffboarding(record)}
              >
                解约擦除
              </Button>
            )}

            {isCurrentTenant ? (
              <Tooltip title="当前登录租户受安全保护，不可停用">
                <Button type="link" size="small" disabled icon={<StopOutlined />}>
                  停用
                </Button>
              </Tooltip>
            ) : isSuspendedOrDisabled ? (
              canEnable && (
                <Popconfirm
                  title="启用租户"
                  description={`确定要重新启用租户【${record.tenantName}】吗？`}
                  okText="确认启用"
                  cancelText="取消"
                  onConfirm={() => handleToggleStatus(record)}
                >
                  <Button type="link" size="small" icon={<CheckCircleOutlined />} className="text-green-600">
                    启用
                  </Button>
                </Popconfirm>
              )
            ) : (
              canDisable && (
                <Popconfirm
                  title="停用租户"
                  description={`确定要停用租户【${record.tenantName}】吗？停用后该租户下所有用户将无法登录。`}
                  okText="确认停用"
                  okButtonProps={{ danger: true }}
                  cancelText="取消"
                  onConfirm={() => handleToggleStatus(record)}
                >
                  <Button type="link" size="small" danger icon={<StopOutlined />}>
                    停用
                  </Button>
                </Popconfirm>
              )
            )}

            <Button
              type="link"
              size="small"
              icon={<SafetyCertificateOutlined />}
              onClick={() => navigate(`/identity/roles?tenantId=${record.id}`)}
            >
              角色
            </Button>

            <Button
              type="link"
              size="small"
              icon={<TeamOutlined />}
              onClick={() => navigate(`/identity/users?tenantId=${record.id}`)}
            >
              用户
            </Button>
          </Space>
        )
      },
    },
  ]

  const packageColumns: TableColumnsType<TenantPackageItem> = [
    {
      title: '套餐编码',
      dataIndex: 'packageCode',
      key: 'packageCode',
      render: (val: string) => <Tag color="blue" className="font-mono">{val}</Tag>,
    },
    {
      title: '套餐名称',
      dataIndex: 'packageName',
      key: 'packageName',
      render: (val: string, pkg) => (
        <div>
          <Text strong>{val}</Text>
          {pkg.description && <div className="text-xs text-gray-500">{pkg.description}</div>}
        </div>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 82,
      render: (val: string) => {
        const meta = PACKAGE_STATUS_TAG_MAP[val] ?? { color: 'default', label: val }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '菜单数',
      key: 'menuCount',
      width: 72,
      align: 'center',
      render: (_, pkg) => <Tag>{pkg.platformMenuIds.length}</Tag>,
    },
    {
      title: '绑定租户',
      dataIndex: 'boundTenantCount',
      key: 'boundTenantCount',
      width: 82,
      align: 'center',
    },
    {
      title: '操作',
      key: 'pkgAction',
      width: 150,
      render: (_, pkg) => (
        <Space size="small">
          <Button type="link" size="small" onClick={() => handleOpenEditPackage(pkg)}>
            编辑
          </Button>
          <Button
            type="link"
            size="small"
            icon={<SyncOutlined />}
            disabled={pkg.status !== 'ACTIVE' || pkg.boundTenantCount <= 0}
            onClick={() => handlePreviewPackageSync(pkg)}
          >
            同步租户
          </Button>
        </Space>
      ),
    },
  ]

  const syncDetailColumns: TableColumnsType<SyncTenantPackageDetail> = [
    { title: '租户编码', dataIndex: 'tenantCode', key: 'tenantCode' },
    {
      title: '新增菜单',
      dataIndex: 'addedCount',
      key: 'addedCount',
      render: (v: number) => <Tag color={v > 0 ? 'green' : 'default'}>+{v}</Tag>,
    },
    {
      title: '回收菜单',
      dataIndex: 'removedCount',
      key: 'removedCount',
      render: (v: number) => <Tag color={v > 0 ? 'red' : 'default'}>-{v}</Tag>,
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      render: (v: string) => <Tag color={v === 'UNCHANGED' ? 'default' : 'blue'}>{v}</Tag>,
    },
  ]

  return (
    <div className="space-y-4">
      <Card bordered={false}>
        <div className="flex items-center justify-between flex-wrap gap-3">
          <div className="flex items-center space-x-3">
            <ApartmentOutlined className="text-2xl text-blue-600" />
            <div>
              <h1 className="text-lg font-semibold text-gray-900 m-0">租户管理</h1>
              <p className="text-xs text-gray-500 m-0">
                平台超级管理员专属功能：集中管理入驻企业租户、标准菜单套餐批量同步及租户安全基线与硬配额
              </p>
            </div>
          </div>
          <Space>
            {canManageTenantGovernance && (
              <Button icon={<AppstoreOutlined />} onClick={handleOpenPackageManager}>
                菜单套餐管理
              </Button>
            )}
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={() => navigate('/system/tenant-bootstrap')}
            >
              初始化新租户
            </Button>
          </Space>
        </div>
      </Card>

      <Card bordered={false}>
        <Form form={filterForm} layout="inline" className="mb-4 flex flex-wrap items-center gap-3">
          <Form.Item name="keyword" label="关键字" className="mb-0">
            <Input
              placeholder="搜索租户 ID / 编码 / 名称"
              allowClear
              prefix={<SearchOutlined className="text-slate-400" />}
              onPressEnter={loadTenants}
              style={{ width: 240 }}
            />
          </Form.Item>
          <Form.Item name="status" label="租户状态" className="mb-0">
            <Select
              placeholder="全部状态"
              allowClear
              style={{ width: 140 }}
              options={[
                { value: 'ACTIVE', label: '正常' },
                { value: 'DISABLED', label: '已停用' },
                { value: 'INITIALIZING', label: '初始化中' },
                { value: 'SUSPENDED', label: '已冻结' },
              ]}
            />
          </Form.Item>
          <Form.Item className="mb-0">
            <Space>
              <Button type="primary" icon={<SearchOutlined />} onClick={loadTenants}>
                查询
              </Button>
              <Button
                onClick={() => {
                  filterForm.resetFields()
                  loadTenants()
                }}
              >
                重置
              </Button>
              <Button icon={<ReloadOutlined />} onClick={loadTenants}>
                刷新
              </Button>
            </Space>
          </Form.Item>
        </Form>

        <Table<TenantItem>
          rowKey="id"
          columns={columns}
          dataSource={tenants}
          loading={loading}
          pagination={{
            showQuickJumper: true,
            showSizeChanger: true,
            defaultPageSize: 10,
            pageSizeOptions: ['10', '20', '50', '100'],
            showTotal: (total) => `共 ${total} 个租户`,
          }}
        />
      </Card>

      {/* 编辑租户抽屉 */}
      <Drawer
        title={`编辑租户【${editingTenant?.tenantCode ?? ''}】`}
        open={editModalVisible}
        onClose={() => setEditModalVisible(false)}
        width={520}
        destroyOnClose
        extra={
          <Space>
            <Button onClick={() => setEditModalVisible(false)}>取消</Button>
            <Button type="primary" loading={editSubmitting} onClick={handleSaveEdit}>
              保存
            </Button>
          </Space>
        }
      >
        <Form form={editForm} layout="vertical" className="mt-4">
          <Form.Item label="租户 ID">
            <Input value={editingTenant?.id} disabled />
          </Form.Item>
          <Form.Item label="租户编码">
            <Input value={editingTenant?.tenantCode} disabled />
          </Form.Item>
          <Form.Item
            name="tenantName"
            label="租户名称"
            rules={[
              { required: true, message: '请输入租户名称' },
              { max: 128, message: '租户名称长度不能超过128个字符' },
            ]}
          >
            <Input placeholder="请输入新的租户名称" maxLength={128} />
          </Form.Item>
          <Alert
            type="info"
            showIcon
            message="租户名称修改后即刻在平台全局生效，租户编码不可更改以维持引用一致性。"
          />
        </Form>
      </Drawer>

      {/* SPEC 48: 分配租户菜单与套餐抽屉 */}
      <Drawer
        title={`分配租户菜单与套餐【${assignTarget?.tenantName ?? ''}】`}
        open={assignDrawerOpen}
        onClose={() => setAssignDrawerOpen(false)}
        width={680}
        destroyOnClose
        extra={
          <Space>
            <Button onClick={() => setAssignDrawerOpen(false)}>取消</Button>
            <Button
              type="primary"
              loading={assignSubmitting}
              disabled={assignLoading || !entitlementView}
              onClick={handleSubmitAssignMenus}
            >
              确认下发
            </Button>
          </Space>
        }
      >
        <Spin spinning={assignLoading}>
          {entitlementView && (
            <div className="space-y-4">
              <Descriptions size="small" bordered column={2}>
                <Descriptions.Item label="租户编码">
                  <Tag color="blue" className="font-mono m-0">
                    {entitlementView.tenantCode}
                  </Tag>
                </Descriptions.Item>
                <Descriptions.Item label="授权版本号">
                  <span className="font-mono">v{entitlementView.entitlementVersion}</span>
                </Descriptions.Item>
                <Descriptions.Item label="当前模式">
                  <Tag color={entitlementView.entitlementMode === 'PACKAGE' ? 'geekblue' : 'purple'}>
                    {entitlementView.entitlementMode === 'PACKAGE' ? '标准套餐' : '自定义菜单'}
                  </Tag>
                </Descriptions.Item>
                <Descriptions.Item label="已授权菜单数">
                  {entitlementView.entitledPlatformMenuIds.length} 项
                </Descriptions.Item>
              </Descriptions>

              <div className="space-y-2">
                <Text strong>分配模式</Text>
                <div>
                  <Radio.Group
                    value={entitlementMode}
                    onChange={(e) => setEntitlementMode(e.target.value as EntitlementMode)}
                    optionType="button"
                    buttonStyle="solid"
                  >
                    <Radio.Button value="PACKAGE">按标准套餐分配</Radio.Button>
                    <Radio.Button value="CUSTOM">自定义菜单集合</Radio.Button>
                  </Radio.Group>
                </div>
              </div>

              {entitlementMode === 'PACKAGE' ? (
                <div className="space-y-2">
                  <Text strong>选择租户套餐</Text>
                  <Select
                    style={{ width: '100%' }}
                    placeholder="请选择生效中的标准套餐"
                    value={selectedPackageId}
                    onChange={(val) => setSelectedPackageId(val)}
                    options={packages
                      .filter((pkg) => pkg.status === 'ACTIVE')
                      .map((pkg) => ({
                        value: pkg.id,
                        label: `${pkg.packageName} (${pkg.packageCode}) · ${pkg.platformMenuIds.length} 项菜单 · 上限 ${pkg.defaultMaxUsers} 人`,
                      }))}
                  />
                  {selectedPackageId && (
                    <Alert
                      type="info"
                      showIcon
                      message={`当前选中套餐共包含 ${effectiveDesiredMenuIds.length} 项有效菜单（自动包含祖先目录节点）。`}
                    />
                  )}
                </div>
              ) : (
                <div className="space-y-2">
                  <div className="flex items-center justify-between gap-2 flex-wrap">
                    <Input
                      placeholder="按菜单标题或 Key 过滤"
                      allowClear
                      prefix={<SearchOutlined className="text-slate-400" />}
                      value={menuSearchKeyword}
                      onChange={(e) => setMenuSearchKeyword(e.target.value)}
                      style={{ width: 260 }}
                    />
                    <Space size="small">
                      <Button size="small" onClick={() => setCheckedMenuKeys(assignableAllIds)}>
                        全选
                      </Button>
                      <Button size="small" onClick={() => setCheckedMenuKeys([])}>
                        清空
                      </Button>
                    </Space>
                  </div>
                  <div className="border rounded p-3 max-h-72 overflow-y-auto bg-slate-50">
                    {filteredAssignableTreeData.length > 0 ? (
                      <Tree
                        checkable
                        defaultExpandAll
                        treeData={filteredAssignableTreeData}
                        checkedKeys={checkedMenuKeys}
                        onCheck={handleAssignTreeCheck}
                      />
                    ) : (
                      <Empty description="暂无可分配租户菜单" />
                    )}
                  </div>
                </div>
              )}

              <Alert
                type={entitlementDiff.removed.length > 0 ? 'warning' : 'info'}
                showIcon
                message={
                  <Space size="middle">
                    <span>预计生效：{effectiveDesiredMenuIds.length} 项</span>
                    <Tag color="green">新增 +{entitlementDiff.added.length}</Tag>
                    <Tag color={entitlementDiff.removed.length > 0 ? 'red' : 'default'}>
                      回收 -{entitlementDiff.removed.length}
                    </Tag>
                  </Space>
                }
                description={
                  entitlementDiff.removed.length > 0
                    ? '警告：回收既有菜单后，将级联裁剪目标租户下所有角色的对应菜单绑定与后端 API 操作权限，请确认并填写变更原因。'
                    : '平台专属控制面菜单（PLATFORM_ONLY）已被系统自动屏蔽，仅允许下发租户可用菜单。'
                }
              />

              <div>
                <Checkbox
                  checked={syncTenantAdminMenus}
                  onChange={(e) => setSyncTenantAdminMenus(e.target.checked)}
                >
                  同步将本次授权菜单全量赋予该租户管理员角色（TENANT_ADMIN）
                </Checkbox>
              </div>

              <div className="space-y-1">
                <Text strong>
                  变更原因 {entitlementDiff.removed.length > 0 && <Text type="danger">*</Text>}
                </Text>
                <Input.TextArea
                  rows={2}
                  maxLength={200}
                  showCount
                  placeholder={
                    entitlementDiff.removed.length > 0
                      ? '回收菜单时必填，将记录至不可篡改审计日志'
                      : '选填：例如「客户升级至企业版套餐」'
                  }
                  value={assignReason}
                  onChange={(e) => setAssignReason(e.target.value)}
                />
              </div>
            </div>
          )}
        </Spin>
      </Drawer>

      {/* SPEC 48: 菜单套餐管理抽屉 */}
      <Drawer
        title="平台租户菜单套餐管理"
        open={packageDrawerOpen}
        onClose={() => setPackageDrawerOpen(false)}
        width={800}
        destroyOnClose
        extra={
          <Button type="primary" icon={<PlusOutlined />} onClick={handleOpenCreatePackage}>
            新建套餐
          </Button>
        }
      >
        <div className="space-y-4">
          <Alert
            type="info"
            showIcon
            message="标准套餐定义租户可用的功能菜单边界与默认配额；修改套餐后可点击「同步租户」先预演差异再批量下发。"
          />
          <Table<TenantPackageItem>
            rowKey="id"
            size="small"
            loading={packageLoading}
            columns={packageColumns}
            dataSource={packages}
            pagination={false}
          />

          {packageFormOpen && (
            <Card
              size="small"
              title={editingPackage ? `编辑套餐【${editingPackage.packageCode}】` : '新建租户菜单套餐'}
              extra={
                <Space>
                  <Button size="small" onClick={() => setPackageFormOpen(false)}>
                    取消
                  </Button>
                  <Button
                    size="small"
                    type="primary"
                    loading={packageSubmitting}
                    onClick={handleSavePackage}
                  >
                    保存套餐
                  </Button>
                </Space>
              }
            >
              <Form form={packageForm} layout="vertical">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <Form.Item
                    name="packageCode"
                    label="套餐编码"
                    rules={[
                      { required: true, message: '请输入套餐编码（如 PRO_EDITION）' },
                      { max: 64, message: '编码最长 64 字符' },
                    ]}
                  >
                    <Input placeholder="例如 PRO_EDITION" disabled={Boolean(editingPackage)} />
                  </Form.Item>
                  <Form.Item
                    name="packageName"
                    label="套餐名称"
                    rules={[
                      { required: true, message: '请输入套餐名称' },
                      { max: 128, message: '名称最长 128 字符' },
                    ]}
                  >
                    <Input placeholder="例如 专业版" />
                  </Form.Item>
                  <Form.Item
                    name="defaultMaxUsers"
                    label="默认用户数上限"
                    rules={[{ required: true, message: '请设置默认用户数上限' }]}
                  >
                    <InputNumber min={1} max={1000000} style={{ width: '100%' }} />
                  </Form.Item>
                  {editingPackage && (
                    <Form.Item name="status" label="套餐状态">
                      <Select
                        options={[
                          { value: 'ACTIVE', label: '生效中' },
                          { value: 'DISABLED', label: '已停用' },
                        ]}
                      />
                    </Form.Item>
                  )}
                </div>
                <Form.Item name="description" label="套餐说明">
                  <Input.TextArea rows={2} maxLength={500} placeholder="说明套餐适用客户与包含模块" />
                </Form.Item>
                <div className="space-y-1">
                  <Text strong>包含的租户可用菜单</Text>
                  <div className="border rounded p-3 max-h-56 overflow-y-auto bg-slate-50">
                    {packageTreeData.length > 0 ? (
                      <Tree
                        checkable
                        defaultExpandAll
                        treeData={packageTreeData}
                        checkedKeys={packageCheckedMenuKeys}
                        onCheck={(checked) => {
                          const keys = Array.isArray(checked) ? checked : checked.checked
                          setPackageCheckedMenuKeys(keys.map(String))
                        }}
                      />
                    ) : (
                      <Empty description="暂无可分配菜单目录" />
                    )}
                  </div>
                </div>
              </Form>
            </Card>
          )}
        </div>
      </Drawer>

      {/* SPEC 48 Phase 2: 套餐批量同步预演弹窗 */}
      <Modal
        title={`批量同步套餐【${syncTargetPkg?.packageName ?? ''}】至绑定租户`}
        open={syncModalOpen}
        onCancel={() => setSyncModalOpen(false)}
        width={640}
        okText="确认批量同步"
        okButtonProps={{
          loading: syncLoading,
          disabled: !syncPreview || syncPreview.affectedTenantCount === 0,
        }}
        onOk={handleExecutePackageSync}
      >
        <Spin spinning={syncLoading}>
          {syncPreview && (
            <div className="space-y-3 py-2">
              <Alert
                type={syncPreview.totalRemovedCount > 0 ? 'warning' : 'info'}
                showIcon
                message={`共绑定 ${syncPreview.boundTenantCount} 个活跃租户，其中 ${syncPreview.affectedTenantCount} 个存在菜单差异（预计新增 +${syncPreview.totalAddedCount}，回收 -${syncPreview.totalRemovedCount}）`}
                description={
                  syncPreview.totalRemovedCount > 0
                    ? '执行同步将级联裁剪回收菜单对应的角色绑定与后端 API 操作权限，并写入平台审计日志。'
                    : '所有绑定租户将按最新套餐菜单集合原子更新。'
                }
              />
              <Table<SyncTenantPackageDetail>
                rowKey="tenantId"
                size="small"
                pagination={false}
                columns={syncDetailColumns}
                dataSource={syncPreview.details}
              />
              <div className="space-y-1">
                <Text strong>同步说明</Text>
                <Input
                  maxLength={200}
                  value={syncReason}
                  onChange={(e) => setSyncReason(e.target.value)}
                  placeholder="填写本次套餐批量同步审计原因"
                />
              </div>
            </div>
          )}
        </Spin>
      </Modal>

      {/* DEF-172: 租户安全基线与硬配额治理抽屉 */}
      <Drawer
        title={`租户安全基线与硬配额【${configTarget?.tenantName ?? ''}】`}
        open={configDrawerOpen}
        onClose={() => setConfigDrawerOpen(false)}
        width={620}
        destroyOnClose
        extra={
          <Space>
            <Button onClick={() => setConfigDrawerOpen(false)}>取消</Button>
            <Button
              type="primary"
              loading={configSubmitting}
              disabled={configLoading || !governanceConfig}
              onClick={handleSaveGovernanceConfig}
            >
              保存配置
            </Button>
          </Space>
        }
      >
        <Spin spinning={configLoading}>
          {governanceConfig && (
            <div className="space-y-4">
              <Card size="small" title="实时资源配额水位">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div>
                    <div className="flex justify-between text-xs mb-1">
                      <span>活跃用户数</span>
                      <span className="font-mono">
                        {governanceConfig.usedUsers} / {governanceConfig.quota.maxUsers}
                      </span>
                    </div>
                    <Progress
                      percent={Math.min(
                        100,
                        Math.round(
                          (governanceConfig.usedUsers / Math.max(1, governanceConfig.quota.maxUsers)) * 100,
                        ),
                      )}
                      status={
                        governanceConfig.usedUsers >= governanceConfig.quota.maxUsers
                          ? 'exception'
                          : 'active'
                      }
                      size="small"
                    />
                  </div>
                  <div>
                    <div className="flex justify-between text-xs mb-1">
                      <span>角色总数</span>
                      <span className="font-mono">
                        {governanceConfig.usedRoles} / {governanceConfig.quota.maxRoles}
                      </span>
                    </div>
                    <Progress
                      percent={Math.min(
                        100,
                        Math.round(
                          (governanceConfig.usedRoles / Math.max(1, governanceConfig.quota.maxRoles)) * 100,
                        ),
                      )}
                      status={
                        governanceConfig.usedRoles >= governanceConfig.quota.maxRoles
                          ? 'exception'
                          : 'active'
                      }
                      size="small"
                    />
                  </div>
                </div>
              </Card>

              <Form form={configForm} layout="vertical">
                <Divider orientation="left" plain>
                  安全与认证基线
                </Divider>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <Form.Item
                    name="minPasswordLength"
                    label="密码最小长度（8–128）"
                    rules={[{ required: true }]}
                  >
                    <InputNumber min={8} max={128} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item
                    name="maxLoginFailures"
                    label="登录失败锁定阈值（3–20 次）"
                    rules={[{ required: true }]}
                  >
                    <InputNumber min={3} max={20} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item
                    name="lockoutMinutes"
                    label="锁定时长（分钟）"
                    rules={[{ required: true }]}
                  >
                    <InputNumber min={1} max={1440} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item
                    name="sessionTtlMinutes"
                    label="会话有效期（分钟）"
                    rules={[{ required: true }]}
                  >
                    <InputNumber min={5} max={43200} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item
                    name="requirePasswordComplexity"
                    label="启用强密码复杂度校验"
                    valuePropName="checked"
                  >
                    <Switch />
                  </Form.Item>
                  <Form.Item
                    name="mfaRequired"
                    label="强制双因素认证（MFA）"
                    valuePropName="checked"
                  >
                    <Switch />
                  </Form.Item>
                </div>
                <Form.Item name="allowedIpCidrs" label="管理后台允许 IP 白名单（逗号分隔 CIDR，留空不限制）">
                  <Input placeholder="例如 10.0.0.0/8, 192.168.1.0/24" maxLength={1024} />
                </Form.Item>
                <Form.Item name="brandName" label="自定义租户品牌名称">
                  <Input placeholder="例如 Acme 企业统一身份门户" maxLength={128} />
                </Form.Item>

                <Divider orientation="left" plain>
                  资源硬配额（写时强制拦截）
                </Divider>
                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <Form.Item name="maxUsers" label="最大活跃用户数" rules={[{ required: true }]}>
                    <InputNumber min={1} max={1000000} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item name="maxRoles" label="最大角色数" rules={[{ required: true }]}>
                    <InputNumber min={1} max={100000} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item name="maxStorageGb" label="文件存储配额（GB）" rules={[{ required: true }]}>
                    <InputNumber min={1} max={100000} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item name="rateLimitRps" label="网关 API 限流（RPS）" rules={[{ required: true }]}>
                    <InputNumber min={1} max={100000} style={{ width: '100%' }} />
                  </Form.Item>
                </div>
              </Form>
            </div>
          )}
        </Spin>
      </Drawer>

      {/* DEF-172 ③: 租户解约与合规擦除状态机抽屉 */}
      <Drawer
        title={`租户解约与合规擦除【${offboardTarget?.tenantName ?? ''}】`}
        open={offboardDrawerOpen}
        onClose={() => setOffboardDrawerOpen(false)}
        width={600}
        destroyOnClose
      >
        <Spin spinning={offboardLoading}>
          <div className="space-y-4">
            <Alert
              type="warning"
              showIcon
              message="租户解约全生命周期：发起解约（立即冻结 + 生成合规快照 + 进入冷静期）→ 冷静期结束 → 二次确认租户编码执行最终擦除。"
            />

            {offboardJob ? (
              <div className="space-y-4">
                <Descriptions size="small" bordered column={2}>
                  <Descriptions.Item label="任务 ID">
                    <span className="font-mono text-xs">{offboardJob.id}</span>
                  </Descriptions.Item>
                  <Descriptions.Item label="当前状态">
                    <Tag
                      color={
                        offboardJob.status === 'COOLING_DOWN'
                          ? 'orange'
                          : offboardJob.status === 'ERASED'
                            ? 'red'
                            : 'default'
                      }
                    >
                      {offboardJob.status}
                    </Tag>
                  </Descriptions.Item>
                  <Descriptions.Item label="冷静期天数">{offboardJob.coolingDays} 天</Descriptions.Item>
                  <Descriptions.Item label="可擦除时间">
                    {dayjs(offboardJob.coolingEndsAt).format('YYYY-MM-DD HH:mm:ss')}
                  </Descriptions.Item>
                  <Descriptions.Item label="解约原因" span={2}>
                    {offboardJob.reason}
                  </Descriptions.Item>
                </Descriptions>

                {offboardJob.exportSnapshotJson && (
                  <div className="space-y-1">
                    <Text strong>合规导出快照（JSON）</Text>
                    <pre className="rounded bg-slate-900 p-3 text-xs text-slate-100 overflow-x-auto">
                      {offboardJob.exportSnapshotJson}
                    </pre>
                  </div>
                )}

                {offboardJob.status === 'COOLING_DOWN' && (
                  <Card size="small" title="冷静期处置">
                    <div className="space-y-3">
                      <Input
                        placeholder={`输入目标租户编码「${offboardTarget?.tenantCode ?? ''}」确认最终擦除`}
                        value={offboardConfirmCode}
                        onChange={(e) => setOffboardConfirmCode(e.target.value)}
                      />
                      <Space>
                        <Button loading={offboardSubmitting} onClick={handleCancelOffboarding}>
                          取消解约
                        </Button>
                        <Button
                          type="primary"
                          danger
                          loading={offboardSubmitting}
                          onClick={handleFinalizeOffboarding}
                        >
                          执行最终擦除
                        </Button>
                      </Space>
                    </div>
                  </Card>
                )}
              </div>
            ) : (
              <Card size="small" title="发起租户解约">
                <div className="space-y-3">
                  <div>
                    <Text strong>冷静期天数（0–90 天）</Text>
                    <div className="mt-1">
                      <InputNumber
                        min={0}
                        max={90}
                        value={offboardCoolingDays}
                        onChange={(v) => setOffboardCoolingDays(Number(v ?? 14))}
                      />
                    </div>
                  </div>
                  <div>
                    <Text strong>解约原因</Text>
                    <Input.TextArea
                      rows={3}
                      maxLength={500}
                      className="mt-1"
                      placeholder="请填写客户解约工单号或合规说明"
                      value={offboardReason}
                      onChange={(e) => setOffboardReason(e.target.value)}
                    />
                  </div>
                  <Button
                    type="primary"
                    danger
                    loading={offboardSubmitting}
                    onClick={handleInitiateOffboarding}
                  >
                    冻结租户并进入解约冷静期
                  </Button>
                </div>
              </Card>
            )}
          </div>
        </Spin>
      </Drawer>
    </div>
  )
}
