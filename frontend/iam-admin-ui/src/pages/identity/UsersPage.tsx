import { useCallback, useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import {
  CheckCircleOutlined,
  DisconnectOutlined,
  DownloadOutlined,
  EditOutlined,
  EyeOutlined,
  KeyOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  StopOutlined,
  UploadOutlined,
  UsergroupAddOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Drawer,
  Empty,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
  TreeSelect,
  Typography,
} from 'antd'
import type { TableColumnsType } from 'antd'
import { resolveErrorMessage } from '@/api/client/errors'
import { bindUserRole, getRoles, getUserRoles } from '@/api/identity/roles'
import {
  batchImportUsers,
  disableUser,
  enableUser,
  issueUserInvitation,
  kickUserSessions,
  listUsers,
  resetUserPassword,
} from '@/api/identity/users'
import type { BatchImportUsersReport, IssueInvitationResult } from '@/api/identity/users'
import { buildUsersCsv, parseBatchUsersCsv } from '@/utils/csvUsers'
import { getOrganizationTree } from '@/api/organization/organizations'
import { listPositions } from '@/api/organization/positions'
import { getTenants } from '@/api/system/tenants'
import type { TenantItem } from '@/api/system/tenants'
import { UserDrawer, type UserDrawerMode } from '@/components/UserDrawer'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { useAuthStore } from '@/stores/auth'
import { dayjs } from '@/utils/dayjs'
import type {
  DisableUserCommand,
  RoleItem,
  UserDetail,
} from '@/types/identity'
import type { DepartmentNode, PositionItem } from '@/types/organization'

const STATUS_TAG: Record<string, { color: string; label: string }> = {
  ACTIVE: { color: 'green', label: '启用' },
  DISABLED: { color: 'red', label: '停用' },
  INVITED: { color: 'blue', label: '已邀请' },
}

interface DisableFormValues {
  userId: string
  reason: string
}

interface BindFormValues {
  userId: string
  roleId: string
}

interface ResetPasswordFormValues {
  newPassword?: string
  reason?: string
}

function renderStatus(status: string) {
  const meta = STATUS_TAG[status] ?? { color: 'default', label: status }
  return <Tag color={meta.color}>{meta.label}</Tag>
}

function renderId(value: string) {
  return (
    <Typography.Text copyable={{ text: value }} className="font-mono text-xs">
      {value}
    </Typography.Text>
  )
}

interface DeptTreeOption {
  title: string
  value: string
  children?: DeptTreeOption[]
}

function toDeptTreeOptions(nodes: DepartmentNode[]): DeptTreeOption[] {
  return nodes.map((n) => ({
    title: n.name,
    value: n.id,
    children: n.children?.length ? toDeptTreeOptions(n.children) : undefined,
  }))
}

function collectDeptNames(nodes: DepartmentNode[], map: Map<string, string>) {
  for (const n of nodes) {
    map.set(n.id, n.name)
    if (n.children?.length) collectDeptNames(n.children, map)
  }
}

export default function UsersPage() {
  const { message } = App.useApp()
  const user = useAuthStore((s) => s.user)
  const [searchParams] = useSearchParams()
  const initialTenantParam = searchParams.get('tenantId') || undefined
  const [draftTenantId, setDraftTenantId] = useState<string | undefined>(initialTenantParam)
  const [draftKeyword, setDraftKeyword] = useState('')
  const [draftDepartmentId, setDraftDepartmentId] = useState<string | undefined>(undefined)
  const [draftStatus, setDraftStatus] = useState<string | undefined>(undefined)

  const [appliedTenantId, setAppliedTenantId] = useState<string | undefined>(initialTenantParam)
  const [appliedKeyword, setAppliedKeyword] = useState<string | undefined>(undefined)
  const [appliedDepartmentId, setAppliedDepartmentId] = useState<string | undefined>(undefined)
  const [appliedStatus, setAppliedStatus] = useState<string | undefined>(undefined)

  const [deptTree, setDeptTree] = useState<DepartmentNode[]>([])
  const [positions, setPositions] = useState<PositionItem[]>([])

  const [tenantList, setTenantList] = useState<TenantItem[]>([])
  // DEF-180：超管身份以服务端裁决为准——租户列表端点仅对平台管理员开放，
  // 成功返回即代表平台权限（单租户初始状态下不再误判），失败一律视为非超管。
  const [tenantsLoaded, setTenantsLoaded] = useState(false)
  const isSuperAdmin = tenantsLoaded
  const { hasOperation } = usePageSchema('identity-users')

  const [users, setUsers] = useState<UserDetail[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(10)
  const [loading, setLoading] = useState(false)

  const [drawerOpen, setDrawerOpen] = useState(false)
  const [drawerMode, setDrawerMode] = useState<UserDrawerMode>('detail')
  const [selectedUser, setSelectedUser] = useState<UserDetail | null>(null)
  const [disableOpen, setDisableOpen] = useState(false)
  const [disablingUser, setDisablingUser] = useState<UserDetail | null>(null)
  const [bindOpen, setBindOpen] = useState(false)
  const [bindingUserId, setBindingUserId] = useState<string | null>(null)
  const [bindingUser, setBindingUser] = useState<UserDetail | null>(null)
  const [availableRoles, setAvailableRoles] = useState<RoleItem[]>([])
  const [userAssignedRoles, setUserAssignedRoles] = useState<RoleItem[]>([])
  const [rolesLoading, setRolesLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)

  const [resetOpen, setResetOpen] = useState(false)
  const [resettingUser, setResettingUser] = useState<UserDetail | null>(null)
  const [resetSuccessModalOpen, setResetSuccessModalOpen] = useState(false)
  const [resetResultData, setResetResultData] = useState<{
    userId: string
    username: string
    password: string
    isTemporary: boolean
  } | null>(null)

  const [disableForm] = Form.useForm<DisableFormValues>()
  const [bindForm] = Form.useForm<BindFormValues>()
  const [resetForm] = Form.useForm<ResetPasswordFormValues>()

  // DEF-182 ①: 批量 CSV 导出与导入
  const [batchModalOpen, setBatchModalOpen] = useState(false)
  const [batchCsvText, setBatchCsvText] = useState('')
  const [batchSubmitting, setBatchSubmitting] = useState(false)
  const [batchReport, setBatchReport] = useState<BatchImportUsersReport | null>(null)

  // DEF-173 ④: INVITED 用户激活链接生成弹窗
  const [inviteModalOpen, setInviteModalOpen] = useState(false)
  const [inviteResult, setInviteResult] = useState<{
    username: string
    activationUrl: string
    data: IssueInvitationResult
  } | null>(null)

  const handleIssueInvitation = async (record: UserDetail) => {
    try {
      const data = await issueUserInvitation(record.userId, record.tenantId)
      const matchedTenant = tenantList.find((t) => t.id === record.tenantId)
      const tenantCode = matchedTenant?.tenantCode || user?.tenantCode || ''
      const origin = typeof window !== 'undefined' ? window.location.origin : ''
      const activationUrl = `${origin}/activate?tenant=${encodeURIComponent(tenantCode)}&token=${encodeURIComponent(data.activationToken)}`
      setInviteResult({
        username: record.username || record.realName || record.userId,
        activationUrl,
        data,
      })
      setInviteModalOpen(true)
      message.success('一次性激活链接已生成')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const handleExportCsv = () => {
    if (users.length === 0) {
      message.info('当前列表无可导出的用户数据')
      return
    }
    const csv = buildUsersCsv(users)
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `iam-users-${dayjs().format('YYYYMMDD-HHmmss')}.csv`
    link.click()
    URL.revokeObjectURL(url)
    message.success(`已导出当前页 ${users.length} 条用户记录（CSV）`)
  }

  const handleBatchImportSubmit = async () => {
    const parsedRows = parseBatchUsersCsv(batchCsvText)
    if (parsedRows.length === 0) {
      message.warning('请粘贴至少一条有效 CSV 用户数据')
      return
    }
    setBatchSubmitting(true)
    try {
      const targetTenant = (isSuperAdmin ? appliedTenantId : user?.tenantId) || user?.tenantId
      const report = await batchImportUsers(parsedRows, targetTenant)
      setBatchReport(report)
      if (report.succeededCount > 0) {
        message.success(`批量导入完成：成功 ${report.succeededCount} 条，失败 ${report.failedCount} 条`)
        void fetchUsers()
      } else {
        message.warning(`批量导入完成：全部 ${report.failedCount} 条失败，请查看明细`)
      }
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setBatchSubmitting(false)
    }
  }

  const isSuperAdminUser = (record?: UserDetail | null) =>
    Boolean(record && isSuperAdmin && user?.tenantId && record.tenantId === user.tenantId && record.isTenantAdmin === true)

  const isTenantAdminUser = (record?: UserDetail | null) =>
    Boolean(record && record.isTenantAdmin === true)

  const isReadOnlyNonAdminTenantUser = (record?: UserDetail | null) =>
    !record
      ? false
      : isSuperAdmin && Boolean(user?.tenantId) && String(record.tenantId ?? '') !== String(user?.tenantId) && !isTenantAdminUser(record)

  const handleOpenCreate = () => {
    setSelectedUser(null)
    setDrawerMode('create')
    setDrawerOpen(true)
  }

  const handleOpenDetail = (record: UserDetail) => {
    setSelectedUser(record)
    setDrawerMode('detail')
    setDrawerOpen(true)
  }

  const handleOpenEdit = (record: UserDetail) => {
    if (isReadOnlyNonAdminTenantUser(record)) {
      message.warning('超级系统管理员只能管理租户管理员，不能修改租户下的其他普通用户数据')
      return
    }
    setSelectedUser(record)
    setDrawerMode('edit')
    setDrawerOpen(true)
  }

  useEffect(() => {
    if (!user?.tenantId) return
    getTenants()
      .then((data) => {
        setTenantList(data)
        setTenantsLoaded(true)
      })
      .catch(() => {
        setTenantList([])
        setTenantsLoaded(false)
      })
  }, [user?.tenantId])

  useEffect(() => {
    const activeTenant = (isSuperAdmin ? appliedTenantId : user?.tenantId) || user?.tenantId
    if (!activeTenant) return
    let cancelled = false
    Promise.all([
      getOrganizationTree(activeTenant).catch(() => []),
      listPositions(activeTenant).catch(() => []),
    ]).then(([tree, pos]) => {
      if (!cancelled) {
        setDeptTree(tree)
        setPositions(pos)
      }
    })
    return () => {
      cancelled = true
    }
  }, [isSuperAdmin, appliedTenantId, user?.tenantId])

  const deptNameMap = useMemo(() => {
    const map = new Map<string, string>()
    collectDeptNames(deptTree, map)
    return map
  }, [deptTree])

  const posNameMap = useMemo(() => {
    const map = new Map<string, string>()
    for (const p of positions) {
      map.set(p.id, p.name)
    }
    return map
  }, [positions])

  const deptFilterTreeData = useMemo(() => toDeptTreeOptions(deptTree), [deptTree])

  const fetchUsers = useCallback(async () => {
    setLoading(true)
    try {
      const targetTenant = isSuperAdmin ? appliedTenantId : user?.tenantId
      const res = await listUsers({
        tenantId: targetTenant,
        page,
        size: pageSize,
        keyword: appliedKeyword,
        departmentId: appliedDepartmentId,
        status: appliedStatus,
      })
      setUsers(res.records ?? [])
      setTotal(res.total ?? 0)
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setLoading(false)
    }
  }, [isSuperAdmin, appliedTenantId, user?.tenantId, page, pageSize, appliedKeyword, appliedDepartmentId, appliedStatus, message])

  const handleSearch = () => {
    setAppliedTenantId(draftTenantId)
    setAppliedKeyword(draftKeyword.trim() || undefined)
    setAppliedDepartmentId(draftDepartmentId)
    setAppliedStatus(draftStatus)
    setPage(1)
  }

  const handleReset = () => {
    setDraftTenantId(undefined)
    setDraftKeyword('')
    setDraftDepartmentId(undefined)
    setDraftStatus(undefined)
    setAppliedTenantId(undefined)
    setAppliedKeyword(undefined)
    setAppliedDepartmentId(undefined)
    setAppliedStatus(undefined)
    setPage(1)
  }

  useEffect(() => {
    void fetchUsers()
  }, [fetchUsers])

  const handleEnable = async (record: UserDetail) => {
    if (isReadOnlyNonAdminTenantUser(record)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    try {
      const targetTenant = record.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      await enableUser(record.userId, targetTenant, {
        version: Number(record.version ?? 0),
        reason: '管理员启用账号',
      })
      message.success(`用户「${record.username}」已启用`)
      void fetchUsers()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const handleDisable = async () => {
    if (!disablingUser) return
    if (String(disablingUser.userId) === String(user?.userId)) {
      message.warning(isSuperAdmin ? '系统管理员不能停用自己' : '租户管理员不能停用自己')
      return
    }
    if (isReadOnlyNonAdminTenantUser(disablingUser)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    try {
      const values = await disableForm.validateFields()
      setSubmitting(true)
      const targetTenant = disablingUser.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      const cmd: DisableUserCommand = {
        version: Number(disablingUser.version ?? 0),
        reason: values.reason.trim(),
      }
      await disableUser(disablingUser.userId, cmd, targetTenant)
      message.success(`用户「${disablingUser.username}」已停用，会话已同步强制失效`)
      setDisableOpen(false)
      setDisablingUser(null)
      void fetchUsers()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setSubmitting(false)
    }
  }

  const handleKickSessions = async (record: UserDetail) => {
    if (String(record.userId) === String(user?.userId)) {
      message.warning('不能强退当前登录账号')
      return
    }
    if (isReadOnlyNonAdminTenantUser(record)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    try {
      const targetTenant = record.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      await kickUserSessions(record.userId, targetTenant)
      message.success(`用户「${record.username}」所有活跃会话已强制下线`)
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const handleResetPassword = async () => {
    if (!resettingUser) return
    if (isReadOnlyNonAdminTenantUser(resettingUser)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    try {
      const values = await resetForm.validateFields()
      setSubmitting(true)
      const targetTenant = resettingUser.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      const res = await resetUserPassword(resettingUser.userId, targetTenant, {
        newPassword: values.newPassword?.trim() || undefined,
        reason: values.reason?.trim() || undefined,
      })
      setResetOpen(false)
      resetForm.resetFields()
      setResetResultData({
        userId: resettingUser.userId,
        username: resettingUser.username,
        password: res.newPassword,
        isTemporary: res.isTemporary,
      })
      setResetSuccessModalOpen(true)
      message.success('密码重置成功')
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setSubmitting(false)
    }
  }

  const handleOpenBindRole = async (record: UserDetail) => {
    if (isReadOnlyNonAdminTenantUser(record)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    setBindingUser(record)
    setBindingUserId(record.userId)
    setUserAssignedRoles([])
    bindForm.resetFields()
    setBindOpen(true)
    setRolesLoading(true)
    try {
      const targetTenantId = record.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      const [roles, assigned] = await Promise.all([
        getRoles(targetTenantId),
        getUserRoles(record.userId, targetTenantId).catch(() => []),
      ])
      const activeRoles = roles.filter((r) => r.status === 'ACTIVE')
      setAvailableRoles(activeRoles)
      setUserAssignedRoles(assigned)
      if (assigned.length > 0) {
        bindForm.setFieldsValue({ roleId: String(assigned[0].id) })
      }
    } catch (err) {
      message.error('获取角色列表失败：' + resolveErrorMessage(err))
    } finally {
      setRolesLoading(false)
    }
  }

  const handleBindRole = async () => {
    if (!bindingUserId) return
    if (bindingUser && isReadOnlyNonAdminTenantUser(bindingUser)) {
      message.warning('超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户')
      return
    }
    try {
      const values = await bindForm.validateFields()
      setSubmitting(true)
      const targetTenant = bindingUser?.tenantId || (isSuperAdmin ? (appliedTenantId || user?.tenantId || '') : (user?.tenantId || ''))
      await bindUserRole(bindingUserId, String(values.roleId).trim(), { version: 0 }, targetTenant)
      message.success('角色绑定成功')
      setBindOpen(false)
      setBindingUserId(null)
      setBindingUser(null)
      void fetchUsers()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setSubmitting(false)
    }
  }

  const columns: TableColumnsType<UserDetail> = [
    { title: '用户ID', dataIndex: 'userId', width: 140, render: renderId },
    ...(isSuperAdmin
      ? [
          {
            title: '所属租户',
            dataIndex: 'tenantId',
            width: 140,
            render: (v: string) => {
              const tenant = tenantList.find((t) => t.id === v)
              return (
                <Tag color={user?.tenantId && v === user.tenantId ? 'gold' : 'geekblue'}>
                  {tenant ? `${tenant.tenantName} (${v})` : `租户 ${v || '-'}`}
                </Tag>
              )
            },
          },
        ]
      : []),
    {
      title: '用户名',
      dataIndex: 'username',
      width: 140,
      render: (v: string, record: UserDetail) => (
        <Button
          type="link"
          className="p-0 font-medium text-blue-600 hover:text-blue-500"
          onClick={() => handleOpenDetail(record)}
        >
          {v}
        </Button>
      ),
    },
    { title: '姓名', dataIndex: 'realName', width: 120, render: (v) => v || '-' },
    {
      title: '归属部门 / 任职',
      key: 'assignments',
      width: 220,
      render: (_, record: UserDetail) => {
        const list = record.assignments ?? []
        const primary = record.primaryAssignment ?? list.find((a) => a.isPrimary)
        const extraCount = list.filter((a) => !a.isPrimary).length
        const primaryDeptId = primary?.departmentId ?? record.departmentId
        if (!primaryDeptId && list.length === 0) {
          return <span className="text-slate-300">未分配</span>
        }
        const primaryName = primaryDeptId
          ? deptNameMap.get(primaryDeptId) ?? `部门 #${primaryDeptId}`
          : '-'
        const primaryPosId = primary?.positionId ?? record.positionId
        const primaryPosName = primaryPosId ? posNameMap.get(primaryPosId) : null
        const tooltipContent = (
          <div className="space-y-1 text-xs">
            {list.map((a) => (
              <div key={a.id}>
                [{a.assignmentType === 'PRIMARY' ? '主部门' : a.assignmentType === 'TEMPORARY' ? '借调' : '兼职'}]{' '}
                {deptNameMap.get(a.departmentId) ?? `部门 #${a.departmentId}`}
                {a.positionId ? ` · ${posNameMap.get(a.positionId) ?? `岗位 #${a.positionId}`}` : ''}
              </div>
            ))}
          </div>
        )
        return (
          <Space size={4} wrap>
            <Tag color="gold" className="!mr-0">
              {primaryName}
              {primaryPosName ? ` · ${primaryPosName}` : ''}
            </Tag>
            {extraCount > 0 && (
              <Tooltip title={tooltipContent}>
                <Tag color="blue" className="!mr-0 cursor-pointer">
                  +{extraCount} 兼职/借调
                </Tag>
              </Tooltip>
            )}
          </Space>
        )
      },
    },
    { title: '邮箱', dataIndex: 'email', ellipsis: true, render: (v) => v || '-' },
    { title: '手机号', dataIndex: 'phone', width: 130, render: (v) => v || '-' },
    { title: '状态', dataIndex: 'status', width: 85, render: renderStatus },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      width: 170,
      render: (v) => (v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 380,
      fixed: 'right',
      render: (_, record) => {
        const isTargetSuper = isSuperAdminUser(record)
        const isTargetAdmin = isTenantAdminUser(record)
        const isReadOnlyNonAdmin = isReadOnlyNonAdminTenantUser(record)
        const isSelf = String(record.userId) === String(user?.userId)
        return (
          <Space size={4}>
            <Button
              type="link"
              size="small"
              icon={<EyeOutlined />}
              onClick={() => handleOpenDetail(record)}
            >
              详情
            </Button>
            {hasOperation('user:update') &&
              (isReadOnlyNonAdmin ? (
                <Tooltip title="超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户">
                  <span>
                    <Button type="link" size="small" icon={<EditOutlined />} disabled>
                      编辑
                    </Button>
                  </span>
                </Tooltip>
              ) : (
                <Button
                  type="link"
                  size="small"
                  icon={<EditOutlined />}
                  onClick={() => handleOpenEdit(record)}
                >
                  编辑
                </Button>
              ))}
            {hasOperation('user:bind-role') &&
              (isReadOnlyNonAdmin ? (
                <Tooltip title="超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户">
                  <span>
                    <Button type="link" size="small" icon={<UsergroupAddOutlined />} disabled>
                      绑角色
                    </Button>
                  </span>
                </Tooltip>
              ) : (
                <Button
                  type="link"
                  size="small"
                  icon={<UsergroupAddOutlined />}
                  onClick={() => void handleOpenBindRole(record)}
                >
                  绑角色
                </Button>
              ))}
            {hasOperation('user:reset-password') && (() => {
              // 是否允许重置密码判断：
              // 1. 系统管理员：可重置系统超级管理员自身和各租户的租户管理员，不能重置租户下的普通用户
              // 2. 租户管理员：只能重置本租户下的普通用户，不能重置任何租户管理员与超管
              let canReset = false
              let tip = ''

              if (isSuperAdmin) {
                if (isTargetAdmin || isTargetSuper) {
                  canReset = true
                } else {
                  canReset = false
                  tip = '系统管理员只能重置租户管理员密码，租户普通用户须由该租户管理员重置'
                }
              } else {
                if (isTargetSuper) {
                  canReset = false
                  tip = '租户管理员无权操作系统超级管理员账号'
                } else if (isTargetAdmin) {
                  canReset = false
                  tip = '租户管理员的密码只能由系统管理员重置'
                } else if (record.tenantId && user?.tenantId && record.tenantId !== user.tenantId) {
                  canReset = false
                  tip = '无权跨租户重置用户密码'
                } else {
                  canReset = true
                }
              }

              if (!canReset) {
                return (
                  <Tooltip title={tip}>
                    <span>
                      <Button type="link" size="small" icon={<KeyOutlined />} disabled>
                        重置密码
                      </Button>
                    </span>
                  </Tooltip>
                )
              }

              return (
                <Button
                  type="link"
                  size="small"
                  icon={<KeyOutlined />}
                  onClick={() => {
                    setResettingUser(record)
                    resetForm.resetFields()
                    setResetOpen(true)
                  }}
                >
                  重置密码
                </Button>
              )
            })()}
            {hasOperation('user:toggle-status') &&
              (isTargetSuper ? (
                <Tag color="gold" className="text-xs">
                  系统根账号
                </Tag>
              ) : isSelf ? (
                <Tooltip title={isSuperAdmin ? '系统管理员不能停用自己' : '租户管理员不能停用自己'}>
                  <span>
                    <Button type="link" size="small" danger icon={<StopOutlined />} disabled>
                      停用
                    </Button>
                  </span>
                </Tooltip>
              ) : isReadOnlyNonAdmin ? (
                <Tooltip
                  title="超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户"
                >
                  <span>
                    <Button
                      type="link"
                      size="small"
                      danger={record.status === 'ACTIVE'}
                      icon={record.status === 'ACTIVE' ? <StopOutlined /> : <CheckCircleOutlined />}
                      disabled
                    >
                      {record.status === 'ACTIVE' ? '停用' : '启用'}
                    </Button>
                  </span>
                </Tooltip>
              ) : record.status === 'ACTIVE' ? (
                <Button
                  type="link"
                  size="small"
                  danger
                  icon={<StopOutlined />}
                  onClick={() => {
                    setDisablingUser(record)
                    disableForm.resetFields()
                    setDisableOpen(true)
                  }}
                >
                  停用
                </Button>
              ) : record.status === 'INVITED' ? (
                <Button
                  type="link"
                  size="small"
                  icon={<KeyOutlined />}
                  onClick={() => void handleIssueInvitation(record)}
                >
                  激活链接
                </Button>
              ) : (
                <Button
                  type="link"
                  size="small"
                  icon={<CheckCircleOutlined />}
                  onClick={() => void handleEnable(record)}
                >
                  启用
                </Button>
              ))}
            {hasOperation('user:kick') &&
              record.status === 'ACTIVE' &&
              (isTargetSuper ? null : isSelf ? (
                <Tooltip title="不能强退当前登录账号">
                  <span>
                    <Button type="link" size="small" danger icon={<DisconnectOutlined />} disabled>
                      强退
                    </Button>
                  </span>
                </Tooltip>
              ) : isReadOnlyNonAdmin ? (
                <Tooltip title="超级系统管理员只能管理租户管理员，不能操作租户下的其他普通用户">
                  <span>
                    <Button type="link" size="small" danger icon={<DisconnectOutlined />} disabled>
                      强退
                    </Button>
                  </span>
                </Tooltip>
              ) : (
                <Popconfirm
                  title="强制下线该用户？"
                  description="该用户的所有设备当前登录会话将立即失效并退出系统。"
                  onConfirm={() => void handleKickSessions(record)}
                  okText="强退"
                  cancelText="取消"
                  okButtonProps={{ danger: true }}
                >
                  <Button type="link" size="small" danger icon={<DisconnectOutlined />}>
                    强退
                  </Button>
                </Popconfirm>
              ))}
          </Space>
        )
      },
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold text-slate-800">用户管理</h1>
          <p className="mt-1 text-sm text-slate-400">
            租户用户全生命周期管理，支持角色绑定、密码重置、账号启停及会话强制失效
          </p>
        </div>
        <Space wrap>
          <Button icon={<DownloadOutlined />} onClick={handleExportCsv} disabled={users.length === 0}>
            导出 CSV
          </Button>
          {hasOperation('user:create') && (
            <Button
              icon={<UploadOutlined />}
              onClick={() => {
                setBatchReport(null)
                setBatchCsvText('username,displayName,email,phone,initialPassword\n')
                setBatchModalOpen(true)
              }}
            >
              批量导入
            </Button>
          )}
          <Button icon={<ReloadOutlined />} onClick={() => void fetchUsers()} loading={loading}>
            刷新
          </Button>
          {hasOperation('user:create') && (
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={handleOpenCreate}
            >
              新建用户
            </Button>
          )}
        </Space>
      </div>

      <Card className="rounded-2xl" styles={{ body: { paddingTop: 16 } }}>
        <div className="mb-4 flex flex-wrap items-center gap-3">
          {isSuperAdmin && (
            <Select
              allowClear
              placeholder="跨租户筛选：全部租户"
              style={{ width: 220 }}
              value={draftTenantId}
              onChange={(val) => setDraftTenantId(val || undefined)}
              options={[
                { value: undefined, label: '全部租户 (跨租户)' },
                ...tenantList.map((t) => ({
                  value: t.id,
                  label: `${t.tenantName} (${t.id})`,
                })),
              ]}
            />
          )}
          <Input
            allowClear
            placeholder="搜索用户名 / 姓名 / 邮箱"
            style={{ width: 260 }}
            prefix={<SearchOutlined className="text-slate-400" />}
            value={draftKeyword}
            onChange={(e) => setDraftKeyword(e.target.value)}
            onPressEnter={handleSearch}
          />
          <TreeSelect
            allowClear
            showSearch
            treeDefaultExpandAll
            treeNodeFilterProp="title"
            placeholder="按部门筛选（含兼职）"
            style={{ width: 210 }}
            value={draftDepartmentId}
            onChange={(val) => setDraftDepartmentId(val || undefined)}
            treeData={deptFilterTreeData}
          />
          <Select
            allowClear
            placeholder="账号状态"
            style={{ width: 130 }}
            value={draftStatus}
            onChange={(val) => setDraftStatus(val)}
            options={[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]}
          />
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>
              查询
            </Button>
            <Button icon={<ReloadOutlined />} onClick={handleReset}>
              重置
            </Button>
          </Space>
        </div>

        <Table<UserDetail>
          rowKey="userId"
          size="middle"
          loading={loading}
          columns={columns}
          dataSource={users}
          scroll={{ x: 1200 }}
          pagination={{
            current: page,
            pageSize,
            total,
            defaultPageSize: 10,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50', '100'],
            onChange: (p, s) => {
              setPage(p)
              setPageSize(s)
            },
            showTotal: (t) => `共 ${t} 名用户`,
          }}
          locale={{
            emptyText: (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description="暂无用户数据"
                className="py-8"
              >
                {hasOperation('user:create') && (
                  <Button type="primary" onClick={handleOpenCreate}>
                    新建用户
                  </Button>
                )}
              </Empty>
            ),
          }}
        />
      </Card>

      <UserDrawer
        open={drawerOpen}
        mode={drawerMode}
        user={selectedUser}
        tenantId={selectedUser?.tenantId || (isSuperAdmin ? appliedTenantId : user?.tenantId)}
        isSuperAdmin={isSuperAdmin}
        tenantList={tenantList}
        canEdit={hasOperation('user:update') && !isReadOnlyNonAdminTenantUser(selectedUser)}
        onClose={() => {
          setDrawerOpen(false)
          setSelectedUser(null)
        }}
        onSuccess={() => {
          void fetchUsers()
        }}
      />

      <Modal
        title="停用用户"
        open={disableOpen}
        onOk={handleDisable}
        onCancel={() => {
          setDisableOpen(false)
          setDisablingUser(null)
        }}
        confirmLoading={submitting}
        okText="确认停用"
        cancelText="取消"
        okButtonProps={{ danger: true }}
        destroyOnClose
      >
        <Form form={disableForm} layout="vertical" className="pt-2" requiredMark={false}>
          <p className="text-sm text-slate-500 mb-3">
            停用用户「{disablingUser?.username}」后，该用户的所有登录会话将立即强制失效，无法再访问受保护资源。
          </p>
          <Form.Item
            name="reason"
            label="停用原因"
            rules={[{ required: true, message: '请输入停用原因' }]}
          >
            <Input.TextArea rows={3} placeholder="例如：员工离职/岗位变动/安全风险" maxLength={256} />
          </Form.Item>
        </Form>
      </Modal>

      <Drawer
        title={
          <div className="flex items-center gap-2">
            <span>绑定用户角色</span>
            {bindingUser && (
              <Tag color="geekblue">{bindingUser.realName || bindingUser.username}</Tag>
            )}
          </div>
        }
        open={bindOpen}
        onClose={() => {
          setBindOpen(false)
          setBindingUserId(null)
          setBindingUser(null)
          setUserAssignedRoles([])
        }}
        width={520}
        destroyOnClose
        extra={
          <Space>
            <Button
              onClick={() => {
                setBindOpen(false)
                setBindingUserId(null)
                setBindingUser(null)
                setUserAssignedRoles([])
              }}
            >
              取消
            </Button>
            <Button type="primary" loading={submitting} onClick={handleBindRole}>
              确认绑定
            </Button>
          </Space>
        }
      >
        <Form form={bindForm} layout="vertical" className="pt-2" requiredMark={false}>
          <div className="mb-4 rounded-xl bg-slate-50 p-3 text-xs border border-slate-100">
            <div className="text-slate-500 mb-1">
              当前用户：<span className="font-semibold text-slate-700">{bindingUser?.username}</span>（租户 {bindingUser?.tenantId}）
            </div>
            <div className="flex items-center gap-2 mt-2">
              <span className="text-slate-500">已分配角色：</span>
              {userAssignedRoles.length > 0 ? (
                <Space size={[4, 4]} wrap>
                  {userAssignedRoles.map((r) => (
                    <Tag key={r.id} color="geekblue">{r.roleName} ({r.roleCode})</Tag>
                  ))}
                </Space>
              ) : (
                <span className="text-slate-400">暂无已分配角色</span>
              )}
            </div>
          </div>
          <Form.Item
            name="roleId"
            label="选择角色"
            rules={[{ required: true, message: '请从角色列表中选择要绑定的角色' }]}
            help="选择新角色进行绑定。若已有角色，将赋予该用户新角色的所有操作与菜单权限。"
          >
            <Select
              placeholder={rolesLoading ? '加载角色列表中...' : '请从角色列表中选择'}
              loading={rolesLoading}
              showSearch
              filterOption={(input, option) =>
                String(option?.label ?? '').toLowerCase().includes(input.toLowerCase())
              }
              options={availableRoles.map((r) => {
                const isAssigned = userAssignedRoles.some((ar) => String(ar.id) === String(r.id))
                return {
                  value: String(r.id),
                  label: `${r.roleName} (${r.roleCode})${isAssigned ? ' [当前已分配]' : ''}`,
                }
              })}
            />
          </Form.Item>
        </Form>
      </Drawer>

      <Drawer
        title={
          <div className="flex items-center gap-2">
            <KeyOutlined className="text-blue-500" />
            <span>重置用户密码</span>
            {resettingUser && (
              <Tag color="blue">{resettingUser.realName || resettingUser.username}</Tag>
            )}
          </div>
        }
        open={resetOpen}
        onClose={() => {
          setResetOpen(false)
          setResettingUser(null)
          resetForm.resetFields()
        }}
        width={520}
        destroyOnClose
        extra={
          <Space>
            <Button
              onClick={() => {
                setResetOpen(false)
                setResettingUser(null)
                resetForm.resetFields()
              }}
            >
              取消
            </Button>
            <Button type="primary" loading={submitting} onClick={handleResetPassword}>
              确认重置
            </Button>
          </Space>
        }
      >
        <Form form={resetForm} layout="vertical" className="pt-2" requiredMark={false}>
          <div className="mb-4 rounded-lg bg-slate-50 p-3 text-xs text-slate-500">
            <div>账号：<span className="font-semibold text-slate-700">{resettingUser?.username}</span></div>
            <div>归属租户：<span className="font-semibold text-slate-700">{resettingUser?.tenantId}</span></div>
            <div className="mt-1 text-slate-400">重置后该用户的所有在线会话将被立即强制下线。</div>
          </div>
          <Form.Item
            name="newPassword"
            label="新密码（留空则系统自动生成高强度临时密码）"
            rules={[
              {
                validator(_, value: string | undefined) {
                  if (!value) return Promise.resolve()
                  if (value.length < 8 || value.length > 128) {
                    return Promise.reject(new Error('新密码长度须为 8–128 个字符'))
                  }
                  return Promise.resolve()
                },
              },
            ]}
          >
            <Input.Password placeholder="可指定新密码（8–128字符），或留空自动生成" autoComplete="new-password" />
          </Form.Item>
          <Form.Item name="reason" label="重置原因（可选）">
            <Input placeholder="例如：用户遗忘密码申请重置" maxLength={128} />
          </Form.Item>
        </Form>
      </Drawer>

      <Modal
        title="密码重置成功"
        open={resetSuccessModalOpen}
        onOk={() => {
          setResetSuccessModalOpen(false)
          setResetResultData(null)
        }}
        onCancel={() => {
          setResetSuccessModalOpen(false)
          setResetResultData(null)
        }}
        footer={[
          <Button
            key="ok"
            type="primary"
            onClick={() => {
              setResetSuccessModalOpen(false)
              setResetResultData(null)
            }}
          >
            我已知晓并已妥善传达
          </Button>,
        ]}
        destroyOnClose
      >
        <div className="py-4 space-y-3">
          <p className="text-sm text-slate-600">
            用户 <Tag color="blue">{resetResultData?.username}</Tag> 的登录密码已重置成功。请妥善传达给该用户：
          </p>
          <div className="flex items-center justify-between rounded-xl bg-slate-100 p-4 border border-slate-200">
            <Typography.Text copyable className="font-mono text-base font-bold text-blue-600">
              {resetResultData?.password}
            </Typography.Text>
            {resetResultData?.isTemporary && (
              <Tag color="orange">系统生成临时密码</Tag>
            )}
          </div>
          <p className="text-xs text-slate-400">
            提示：用户使用新密码登录后，可通过右上角「修改密码」菜单自行更新。
          </p>
        </div>
      </Modal>

      <Modal
        title="批量导入用户（CSV）"
        open={batchModalOpen}
        onCancel={() => setBatchModalOpen(false)}
        width={680}
        okText="开始导入"
        okButtonProps={{ loading: batchSubmitting }}
        onOk={() => void handleBatchImportSubmit()}
        destroyOnClose
      >
        <div className="space-y-3 py-2">
          <Alert
            type="info"
            showIcon
            message="格式：username,displayName,email,phone,initialPassword（每行一条，单次上限 200 条）"
            description="系统按行执行租户用户数硬配额与字段校验，单行失败不会中断其他有效行导入。"
          />
          <Input.TextArea
            rows={7}
            className="font-mono text-xs"
            value={batchCsvText}
            onChange={(e) => setBatchCsvText(e.target.value)}
            placeholder={'username,displayName,email,phone,initialPassword\nalice_01,张三,alice@example.com,13800138001,InitPass123!'}
          />
          {batchReport && (
            <div className="space-y-2">
              <Alert
                type={batchReport.failedCount > 0 ? 'warning' : 'success'}
                showIcon
                message={`导入完成：总计 ${batchReport.totalCount} 条，成功 ${batchReport.succeededCount} 条，失败 ${batchReport.failedCount} 条`}
              />
              <Table
                rowKey="rowNumber"
                size="small"
                pagination={{ pageSize: 5 }}
                dataSource={batchReport.items}
                columns={[
                  { title: '行号', dataIndex: 'rowNumber', width: 64 },
                  { title: '账号', dataIndex: 'identityValue', width: 140 },
                  {
                    title: '结果',
                    dataIndex: 'success',
                    width: 80,
                    render: (ok: boolean) => (
                      <Tag color={ok ? 'green' : 'red'}>{ok ? '成功' : '失败'}</Tag>
                    ),
                  },
                  {
                    title: '详情',
                    key: 'detail',
                    render: (_, item) =>
                      item.success
                        ? `用户 ID: ${item.userId ?? '-'}`
                        : `${item.errorCode ?? ''} ${item.errorMessage ?? ''}`.trim(),
                  },
                ]}
              />
            </div>
          )}
        </div>
      </Modal>

      <Modal
        title="受邀账号激活链接"
        open={inviteModalOpen}
        onOk={() => setInviteModalOpen(false)}
        onCancel={() => setInviteModalOpen(false)}
        footer={[
          <Button key="ok" type="primary" onClick={() => setInviteModalOpen(false)}>
            我已复制并知晓
          </Button>,
        ]}
        destroyOnClose
      >
        {inviteResult && (
          <div className="space-y-3 py-2">
            <Alert
              type="info"
              showIcon
              message={`用户【${inviteResult.username}】的一次性激活链接（仅展示本次，服务端仅存 SHA-256 哈希）`}
              description={`有效期至：${dayjs(inviteResult.data.expiresAt).format('YYYY-MM-DD HH:mm:ss')}`}
            />
            <div className="rounded-xl bg-slate-100 p-3 border border-slate-200 break-all">
              <Typography.Text copyable className="font-mono text-xs text-blue-700">
                {inviteResult.activationUrl}
              </Typography.Text>
            </div>
          </div>
        )}
      </Modal>
    </div>
  )
}
