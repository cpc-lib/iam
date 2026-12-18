import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  ApartmentOutlined,
  ArrowLeftOutlined,
  CalendarOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  CrownOutlined,
  DeleteOutlined,
  EditOutlined,
  IdcardOutlined,
  MailOutlined,
  PhoneOutlined,
  PlusCircleOutlined,
  PlusOutlined,
  SaveOutlined,
  UserOutlined,
} from '@ant-design/icons'
import {
  App,
  Avatar,
  Button,
  DatePicker,
  Descriptions,
  Drawer,
  Form,
  Input,
  Popconfirm,
  Select,
  Space,
  Spin,
  Switch,
  Tag,
  TreeSelect,
  Typography,
} from 'antd'
import type { Dayjs } from 'dayjs'
import type { IdentityType } from '@/api/client/auth'
import { resolveErrorMessage } from '@/api/client/errors'
import { getUserRoles } from '@/api/identity/roles'
import {
  createUser,
  getUserDetail,
  listUserAssignments,
  removeUserAssignment,
  setPrimaryUserAssignment,
  updateUser,
} from '@/api/identity/users'
import { getOrganizationTree } from '@/api/organization/organizations'
import { listPositions } from '@/api/organization/positions'
import type { TenantItem } from '@/api/system/tenants'
import type {
  AssignmentType,
  CreateUserRequest,
  RoleItem,
  UpdateUserRequest,
  UserAssignmentInput,
  UserAssignmentItem,
  UserDetail,
} from '@/types/identity'
import type { DepartmentNode, PositionItem } from '@/types/organization'
import { dayjs } from '@/utils/dayjs'

export type UserDrawerMode = 'create' | 'edit' | 'detail'

const IDENTITY_TYPE_OPTIONS = [
  { value: 'USERNAME', label: '用户名' },
  { value: 'EMAIL', label: '邮箱' },
  { value: 'PHONE', label: '手机号' },
]

const ASSIGNMENT_TYPE_OPTIONS: { value: AssignmentType; label: string }[] = [
  { value: 'PRIMARY', label: '主部门' },
  { value: 'SECONDARY', label: '兼职/兼岗' },
  { value: 'TEMPORARY', label: '限时借调' },
]

const ASSIGNMENT_TYPE_TAG: Record<string, { color: string; label: string }> = {
  PRIMARY: { color: 'gold', label: '主部门' },
  SECONDARY: { color: 'blue', label: '兼职' },
  TEMPORARY: { color: 'purple', label: '借调' },
}

export interface UserDrawerProps {
  /** 控制抽屉显隐 */
  open: boolean
  /** 模式：'create' 新建用户 / 'edit' 编辑资料 / 'detail' 查看详情，默认为 'detail' */
  mode?: UserDrawerMode
  /** 用户对象（首屏渲染直接可用） */
  user?: UserDetail | null
  /** 用户 ID（用于异步加载最新详情） */
  userId?: string | null
  /** 租户 ID */
  tenantId?: string
  /** 是否系统超级管理员 */
  isSuperAdmin?: boolean
  /** 租户列表（用于超管新建用户时选择所属租户） */
  tenantList?: TenantItem[]
  /** 是否具备编辑权限，默认为 true */
  canEdit?: boolean
  /** 关闭回调 */
  onClose: () => void
  /** 创建或编辑保存成功回调 */
  onSuccess?: (user?: UserDetail) => void
}

interface AssignmentFormRow {
  departmentId?: string
  positionId?: string | null
  assignmentType?: AssignmentType
  effectiveTo?: Dayjs | null
}

interface CreateFormValues {
  formTenantId?: string
  displayName: string
  identityType: IdentityType
  identity: string
  initialPassword?: string
  email?: string
  phone?: string
  assignments?: AssignmentFormRow[]
}

interface EditFormValues {
  realName?: string
  email?: string
  phone?: string
  assignments?: AssignmentFormRow[]
}

interface TreeSelectNode {
  title: string
  value: string
  disabled?: boolean
  children?: TreeSelectNode[]
}

function buildDeptTreeSelect(nodes: DepartmentNode[]): TreeSelectNode[] {
  return nodes.map((node) => ({
    title: `${node.name} (${node.code})`,
    value: node.id,
    disabled: node.status !== 'ACTIVE',
    children: node.children && node.children.length > 0 ? buildDeptTreeSelect(node.children) : undefined,
  }))
}

function flattenDeptNames(nodes: DepartmentNode[], map: Map<string, string>) {
  for (const node of nodes) {
    map.set(node.id, node.name)
    if (node.children && node.children.length > 0) {
      flattenDeptNames(node.children, map)
    }
  }
}

function validateAndBuildAssignmentInputs(rows?: AssignmentFormRow[]): {
  inputs?: UserAssignmentInput[]
  error?: string
} {
  if (!rows || rows.length === 0) {
    return { inputs: [] }
  }
  const seen = new Set<string>()
  let primaryCount = 0
  const inputs: UserAssignmentInput[] = []
  for (let i = 0; i < rows.length; i++) {
    const row = rows[i]
    if (!row?.departmentId) {
      return { error: `第 ${i + 1} 条任职记录未选择部门` }
    }
    const type: AssignmentType = row.assignmentType ?? (i === 0 ? 'PRIMARY' : 'SECONDARY')
    if (type === 'PRIMARY') {
      primaryCount++
    }
    const key = `${row.departmentId}:${row.positionId ?? '0'}`
    if (seen.has(key)) {
      return { error: '存在重复的部门与岗位任职记录，请合并或移除重复项' }
    }
    seen.add(key)
    if (type === 'TEMPORARY') {
      if (!row.effectiveTo) {
        return { error: `第 ${i + 1} 条限时借调任职必须设置截止时间` }
      }
      if (!row.effectiveTo.isAfter(dayjs())) {
        return { error: `第 ${i + 1} 条限时借调截止时间必须晚于当前时间` }
      }
    }
    inputs.push({
      departmentId: String(row.departmentId),
      positionId: row.positionId ? String(row.positionId) : null,
      assignmentType: type,
      sortOrder: i,
      effectiveTo: row.effectiveTo ? row.effectiveTo.toISOString() : null,
    })
  }
  if (primaryCount !== 1) {
    return { error: '存在生效任职时，必须且仅能指定一条「主部门」任职' }
  }
  return { inputs }
}

export function UserDrawer({
  open,
  mode = 'detail',
  user,
  userId,
  tenantId,
  isSuperAdmin = false,
  tenantList = [],
  canEdit = true,
  onClose,
  onSuccess,
}: UserDrawerProps) {
  const { message } = App.useApp()
  const [currentMode, setCurrentMode] = useState<UserDrawerMode>(mode)
  const [currentUser, setCurrentUser] = useState<UserDetail | null>(user ?? null)
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [userRoles, setUserRoles] = useState<RoleItem[]>([])
  const [rolesLoading, setRolesLoading] = useState(false)

  const [deptTree, setDeptTree] = useState<DepartmentNode[]>([])
  const [positions, setPositions] = useState<PositionItem[]>([])
  const [assignments, setAssignments] = useState<UserAssignmentItem[]>([])
  const [assignmentsLoading, setAssignmentsLoading] = useState(false)
  const [includeHistory, setIncludeHistory] = useState(false)
  const [assignmentActionLoading, setAssignmentActionLoading] = useState(false)

  const [createForm] = Form.useForm<CreateFormValues>()
  const [editForm] = Form.useForm<EditFormValues>()

  const effectiveTenantId = currentUser?.tenantId || user?.tenantId || tenantId || ''

  const deptNameMap = useMemo(() => {
    const map = new Map<string, string>()
    flattenDeptNames(deptTree, map)
    return map
  }, [deptTree])

  const posNameMap = useMemo(() => {
    const map = new Map<string, string>()
    for (const p of positions) {
      map.set(p.id, p.name)
    }
    return map
  }, [positions])

  const deptTreeSelectData = useMemo(() => buildDeptTreeSelect(deptTree), [deptTree])
  const positionOptions = useMemo(
    () =>
      positions.map((p) => ({
        value: p.id,
        label: `${p.name} (${p.code})${p.status !== 'ACTIVE' ? ' [已停用]' : ''}`,
        disabled: p.status !== 'ACTIVE',
      })),
    [positions],
  )

  useEffect(() => {
    setCurrentMode(mode)
  }, [mode])

  useEffect(() => {
    if (user) {
      setCurrentUser(user)
    }
  }, [user])

  // 加载部门树与岗位选项（供下拉选择和名称回显）
  useEffect(() => {
    if (!open || !effectiveTenantId) return
    let cancelled = false
    Promise.all([
      getOrganizationTree(effectiveTenantId).catch(() => []),
      listPositions(effectiveTenantId).catch(() => []),
    ]).then(([tree, pos]) => {
      if (!cancelled) {
        setDeptTree(tree)
        setPositions(pos)
      }
    })
    return () => {
      cancelled = true
    }
  }, [open, effectiveTenantId])

  useEffect(() => {
    if (open && currentMode === 'create') {
      createForm.resetFields()
      if (isSuperAdmin && tenantId) {
        createForm.setFieldsValue({
          formTenantId: tenantId,
          identityType: 'USERNAME',
          assignments: [],
        })
      } else {
        createForm.setFieldsValue({
          identityType: 'USERNAME',
          assignments: [],
        })
      }
    }
  }, [open, currentMode, isSuperAdmin, tenantId, createForm])

  const refreshDetail = useCallback(async () => {
    const targetUserId = user?.userId || userId
    const targetTenantId = user?.tenantId || tenantId
    if (!targetUserId || !targetTenantId) return
    try {
      setLoading(true)
      const data = await getUserDetail(targetUserId, targetTenantId)
      if (data) {
        setCurrentUser(data)
      }
    } catch {
      // 保持现存 user，静默降级
    } finally {
      setLoading(false)
    }
  }, [user, userId, tenantId])

  const refreshAssignments = useCallback(
    async (historyFlag: boolean) => {
      const targetUserId = currentUser?.userId || user?.userId || userId
      const targetTenantId = currentUser?.tenantId || user?.tenantId || tenantId
      if (!targetUserId || !targetTenantId) return
      setAssignmentsLoading(true)
      try {
        const list = await listUserAssignments(targetUserId, targetTenantId, historyFlag)
        setAssignments(list)
      } catch {
        setAssignments(currentUser?.assignments ?? [])
      } finally {
        setAssignmentsLoading(false)
      }
    },
    [currentUser?.userId, currentUser?.tenantId, currentUser?.assignments, user?.userId, user?.tenantId, userId, tenantId],
  )

  useEffect(() => {
    if (open && (currentMode === 'detail' || currentMode === 'edit')) {
      void refreshDetail()
    }
  }, [open, currentMode, refreshDetail])

  useEffect(() => {
    if (open && (currentMode === 'detail' || currentMode === 'edit')) {
      void refreshAssignments(currentMode === 'detail' ? includeHistory : false)
    } else if (!open) {
      setAssignments([])
      setIncludeHistory(false)
    }
  }, [open, currentMode, includeHistory, refreshAssignments])

  useEffect(() => {
    const targetUserId = currentUser?.userId || user?.userId || userId
    const targetTenantId = currentUser?.tenantId || user?.tenantId || tenantId
    let cancelled = false
    if (open && currentMode === 'detail' && targetUserId && targetTenantId) {
      setRolesLoading(true)
      getUserRoles(targetUserId, targetTenantId)
        .then((roles) => {
          if (!cancelled) setUserRoles(roles)
        })
        .catch(() => {
          if (!cancelled) setUserRoles([])
        })
        .finally(() => {
          if (!cancelled) setRolesLoading(false)
        })
    } else if (!open) {
      setUserRoles([])
    }
    return () => {
      cancelled = true
    }
  }, [open, currentMode, currentUser?.userId, currentUser?.tenantId, user?.userId, user?.tenantId, userId, tenantId])

  useEffect(() => {
    if (open && currentMode === 'edit' && currentUser) {
      const activeList = (assignments.length > 0 ? assignments : currentUser.assignments ?? []).filter(
        (a) => a.status === 'ACTIVE',
      )
      editForm.setFieldsValue({
        realName: currentUser.realName || undefined,
        email: currentUser.email || undefined,
        phone: currentUser.phone || undefined,
        assignments: activeList.map((a) => ({
          departmentId: a.departmentId,
          positionId: a.positionId ?? undefined,
          assignmentType: a.assignmentType,
          effectiveTo: a.effectiveTo ? dayjs(a.effectiveTo) : null,
        })),
      })
    }
  }, [open, currentMode, currentUser, assignments, editForm])

  const handleSetPrimary = async (assignment: UserAssignmentItem) => {
    if (!currentUser) return
    const targetTenant = currentUser.tenantId || tenantId || ''
    try {
      setAssignmentActionLoading(true)
      await setPrimaryUserAssignment(currentUser.userId, assignment.id, targetTenant, false)
      message.success('已原子切换主部门')
      await Promise.all([refreshDetail(), refreshAssignments(includeHistory)])
      onSuccess?.()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setAssignmentActionLoading(false)
    }
  }

  const handleRemoveAssignment = async (assignment: UserAssignmentItem) => {
    if (!currentUser) return
    const targetTenant = currentUser.tenantId || tenantId || ''
    try {
      setAssignmentActionLoading(true)
      await removeUserAssignment(currentUser.userId, assignment.id, targetTenant)
      message.success('已解除该任职记录')
      await Promise.all([refreshDetail(), refreshAssignments(includeHistory)])
      onSuccess?.()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setAssignmentActionLoading(false)
    }
  }

  const handleCreateSubmit = async () => {
    try {
      const values = await createForm.validateFields()
      const targetTenant = isSuperAdmin
        ? (values.formTenantId || tenantId || '')
        : (tenantId || '')
      if (!targetTenant) {
        message.warning('缺少有效租户上下文，请重新登录后再试')
        return
      }
      if (isSuperAdmin && tenantId && String(targetTenant) !== String(tenantId)) {
        message.warning('跨租户用户创建受安全策略保护，请在当前管理租户下操作')
        return
      }
      const checked = validateAndBuildAssignmentInputs(values.assignments)
      if (checked.error) {
        message.warning(checked.error)
        return
      }
      setSubmitting(true)
      const req: CreateUserRequest = {
        displayName: values.displayName.trim(),
        identity: { type: values.identityType, value: values.identity.trim() },
        initialPassword: values.initialPassword || undefined,
        email: values.email?.trim() || undefined,
        phone: values.phone?.trim() || undefined,
        assignments: checked.inputs && checked.inputs.length > 0 ? checked.inputs : undefined,
      }
      await createUser(req, targetTenant)
      message.success('用户创建成功')
      createForm.resetFields()
      onSuccess?.()
      onClose()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  const handleEditSubmit = async () => {
    if (!currentUser) return
    const isTargetAdmin = currentUser.isTenantAdmin === true
    if (isSuperAdmin && tenantId && String(currentUser.tenantId ?? '') !== String(tenantId) && !isTargetAdmin) {
      message.warning('平台管理员仅可管理跨租户管理员，不能修改其他租户普通用户数据')
      return
    }
    try {
      const values = await editForm.validateFields()
      const checked = validateAndBuildAssignmentInputs(values.assignments)
      if (checked.error) {
        message.warning(checked.error)
        return
      }
      setSubmitting(true)
      const targetTenant = currentUser.tenantId || tenantId || ''
      const trimmedName = values.realName?.trim() || currentUser.username
      const req: UpdateUserRequest = {
        displayName: trimmedName,
        realName: values.realName?.trim() || undefined,
        email: values.email?.trim() || undefined,
        phone: values.phone?.trim() || undefined,
        assignments: checked.inputs ?? [],
        version: currentUser.version ?? 0,
      }
      const res = await updateUser(currentUser.userId, targetTenant, req)
      message.success('用户资料与任职信息更新成功')
      const updatedUser: UserDetail = {
        ...currentUser,
        realName: req.realName ?? null,
        email: req.email ?? null,
        phone: req.phone ?? null,
        version: res.version ?? (currentUser.version ?? 0) + 1,
        updatedAt: new Date().toISOString(),
      }
      setCurrentUser(updatedUser)
      await refreshAssignments(includeHistory)
      onSuccess?.(updatedUser)
      if (mode === 'edit') {
        onClose()
      } else {
        setCurrentMode('detail')
      }
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  const renderAssignmentEditor = (formInstance: typeof createForm | typeof editForm) => (
    <div className="mt-2 rounded-xl border border-slate-200 bg-slate-50/60 p-3">
      <div className="mb-2 flex items-center justify-between">
        <span className="text-sm font-medium text-slate-700">
          <ApartmentOutlined className="mr-1.5 text-blue-500" />
          部门与岗位任职（支持一人多部门/兼岗/借调）
        </span>
        <span className="text-xs text-slate-400">有任职时须且仅指定 1 个主部门</span>
      </div>
      <Form.List name="assignments">
        {(fields, { add, remove }) => (
          <div className="space-y-3">
            {fields.map((field, index) => (
              <div
                key={field.key}
                className="rounded-lg border border-slate-200 bg-white p-3 shadow-xs"
              >
                <div className="mb-2 flex items-center justify-between">
                  <span className="text-xs font-medium text-slate-500">
                    任职 #{index + 1}
                  </span>
                  <Button
                    type="link"
                    danger
                    size="small"
                    icon={<DeleteOutlined />}
                    onClick={() => remove(field.name)}
                  >
                    移除
                  </Button>
                </div>
                <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <Form.Item
                    name={[field.name, 'departmentId']}
                    label="归属部门"
                    className="!mb-2"
                    rules={[{ required: true, message: '请选择部门' }]}
                  >
                    <TreeSelect
                      showSearch
                      treeDefaultExpandAll
                      treeNodeFilterProp="title"
                      placeholder="选择所属部门"
                      treeData={deptTreeSelectData}
                    />
                  </Form.Item>
                  <Form.Item
                    name={[field.name, 'positionId']}
                    label="担任岗位（可选）"
                    className="!mb-2"
                  >
                    <Select
                      allowClear
                      showSearch
                      optionFilterProp="label"
                      placeholder="选择岗位"
                      options={positionOptions}
                    />
                  </Form.Item>
                  <Form.Item
                    name={[field.name, 'assignmentType']}
                    label="任职性质"
                    className="!mb-0"
                    rules={[{ required: true, message: '请选择任职性质' }]}
                  >
                    <Select options={ASSIGNMENT_TYPE_OPTIONS} />
                  </Form.Item>
                  <Form.Item
                    noStyle
                    shouldUpdate={(prev, cur) =>
                      prev?.assignments?.[field.name]?.assignmentType !==
                      cur?.assignments?.[field.name]?.assignmentType
                    }
                  >
                    {() => {
                      const type = formInstance.getFieldValue([
                        'assignments',
                        field.name,
                        'assignmentType',
                      ]) as AssignmentType | undefined
                      if (type !== 'TEMPORARY') {
                        return null
                      }
                      return (
                        <Form.Item
                          name={[field.name, 'effectiveTo']}
                          label="借调截止时间"
                          className="!mb-0"
                          rules={[{ required: true, message: '限时借调必须填写截止时间' }]}
                        >
                          <DatePicker
                            showTime
                            className="w-full"
                            placeholder="选择到期时间"
                          />
                        </Form.Item>
                      )
                    }}
                  </Form.Item>
                </div>
              </div>
            ))}
            <Button
              type="dashed"
              block
              icon={<PlusOutlined />}
              onClick={() =>
                add({
                  assignmentType: fields.length === 0 ? 'PRIMARY' : 'SECONDARY',
                })
              }
            >
              添加部门任职
            </Button>
          </div>
        )}
      </Form.List>
    </div>
  )

  const isTenantAdmin = currentUser?.isTenantAdmin === true
  const isCurrentTenantMember = Boolean(tenantId && currentUser?.tenantId === tenantId)

  const drawerTitle = (
    <div className="flex items-center gap-2">
      {currentMode === 'create' ? (
        <>
          <PlusCircleOutlined className="text-blue-500 text-lg" />
          <span className="font-semibold text-slate-800">新建用户</span>
        </>
      ) : currentMode === 'detail' ? (
        <>
          <IdcardOutlined className="text-blue-500 text-lg" />
          <span className="font-semibold text-slate-800">用户详情与任职</span>
        </>
      ) : (
        <>
          <EditOutlined className="text-blue-500 text-lg" />
          <span className="font-semibold text-slate-800">编辑用户资料与任职</span>
        </>
      )}
    </div>
  )

  const drawerExtra = (
    <Space size={8}>
      {currentMode === 'detail' && canEdit && (
        <Button
          type="link"
          size="small"
          icon={<EditOutlined />}
          onClick={() => setCurrentMode('edit')}
        >
          编辑资料与任职
        </Button>
      )}
      {currentMode === 'edit' && mode === 'detail' && (
        <Button
          type="link"
          size="small"
          icon={<ArrowLeftOutlined />}
          onClick={() => setCurrentMode('detail')}
        >
          返回详情
        </Button>
      )}
    </Space>
  )

  const drawerFooter = (
    <div className="flex items-center justify-between">
      <span className="text-xs text-slate-400">
        {currentMode === 'create'
          ? '新建完成即可登录或绑定角色'
          : `ID: ${currentUser?.userId || '-'}`}
      </span>
      <Space>
        {currentMode === 'create' ? (
          <>
            <Button onClick={onClose}>取消</Button>
            <Button
              type="primary"
              loading={submitting}
              onClick={() => void handleCreateSubmit()}
            >
              创建用户
            </Button>
          </>
        ) : currentMode === 'detail' ? (
          <>
            <Button onClick={onClose}>关闭</Button>
            {canEdit && (
              <Button
                type="primary"
                icon={<EditOutlined />}
                onClick={() => setCurrentMode('edit')}
              >
                编辑资料与任职
              </Button>
            )}
          </>
        ) : (
          <>
            <Button
              onClick={() => {
                if (mode === 'edit') {
                  onClose()
                } else {
                  setCurrentMode('detail')
                }
              }}
            >
              取消
            </Button>
            <Button
              type="primary"
              icon={<SaveOutlined />}
              loading={submitting}
              onClick={() => void handleEditSubmit()}
            >
              保存修改
            </Button>
          </>
        )}
      </Space>
    </div>
  )

  return (
    <Drawer
      title={drawerTitle}
      extra={drawerExtra}
      footer={drawerFooter}
      open={open}
      onClose={onClose}
      width={640}
      destroyOnClose
      maskClosable
    >
      <Spin spinning={loading}>
        {currentMode === 'create' ? (
          <div>
            <div className="mb-4 rounded-xl bg-blue-50/50 p-3 text-xs text-slate-600 border border-blue-100/60 leading-relaxed">
              在租户下录入新成员账号，可直接配置主部门与兼职/借调任职。账号创建完成后，可在列表点击「绑角色」分配权限。
            </div>
            <Form form={createForm} layout="vertical" className="pt-1" requiredMark={false}>
              {isSuperAdmin && (
                <Form.Item
                  name="formTenantId"
                  label="所属租户"
                  rules={[{ required: true, message: '请选择所属租户' }]}
                >
                  <Select
                    placeholder="请选择所属租户"
                    options={tenantList.map((t) => ({
                      value: t.id,
                      label: `${t.tenantName} (${t.id})${tenantId && t.id !== tenantId ? ' [跨租户只读]' : ''}`,
                      disabled: Boolean(tenantId && t.id !== tenantId),
                    }))}
                  />
                </Form.Item>
              )}
              <Form.Item
                name="displayName"
                label="显示名称 / 真实姓名"
                rules={[{ required: true, message: '请输入显示名称' }]}
              >
                <Input placeholder="例如：张三" maxLength={64} />
              </Form.Item>
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <Form.Item
                  name="identityType"
                  label="凭据类型"
                  initialValue="USERNAME"
                  rules={[{ required: true }]}
                >
                  <Select options={IDENTITY_TYPE_OPTIONS} />
                </Form.Item>
                <Form.Item
                  name="identity"
                  label="登录凭据值"
                  rules={[{ required: true, message: '请输入登录账号/凭据值' }]}
                >
                  <Input placeholder="与凭据类型对应，如用户名/邮箱/手机号" maxLength={128} />
                </Form.Item>
              </div>
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <Form.Item
                  name="email"
                  label="工作邮箱（可选）"
                  rules={[{ type: 'email', message: '请输入合法邮箱' }]}
                >
                  <Input placeholder="name@example.com" maxLength={128} />
                </Form.Item>
                <Form.Item name="phone" label="手机号（可选）">
                  <Input placeholder="13800138000" maxLength={32} />
                </Form.Item>
              </div>
              <Form.Item
                name="initialPassword"
                label="初始密码（可选）"
                rules={[
                  {
                    validator: (_, value?: string) => {
                      if (!value) return Promise.resolve()
                      if (value.length < 15 || value.length > 128) {
                        return Promise.reject(new Error('自定义初始密码长度需在 15-128 位之间'))
                      }
                      return Promise.resolve()
                    },
                  },
                ]}
              >
                <Input.Password placeholder="留空则由系统生成临时初始密码（填写时至少 15 位）" maxLength={128} />
              </Form.Item>

              {renderAssignmentEditor(createForm)}
            </Form>
          </div>
        ) : currentUser ? (
          <div>
            {currentMode === 'detail' ? (
              <div className="space-y-6">
                <div className="rounded-2xl bg-gradient-to-r from-blue-50/70 via-indigo-50/40 to-slate-50 p-5 border border-blue-100/60 shadow-sm">
                  <div className="flex items-center gap-4">
                    <Avatar
                      size={54}
                      className="bg-blue-600 font-semibold text-xl shadow-md"
                      icon={<UserOutlined />}
                    >
                      {(currentUser.realName || currentUser.username || 'U').slice(0, 1).toUpperCase()}
                    </Avatar>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <h3 className="text-lg font-bold text-slate-800 truncate m-0">
                          {currentUser.realName || currentUser.username}
                        </h3>
                        {currentUser.status === 'ACTIVE' ? (
                          <Tag color="green" icon={<CheckCircleOutlined />}>启用</Tag>
                        ) : currentUser.status === 'DISABLED' ? (
                          <Tag color="red" icon={<CloseCircleOutlined />}>停用</Tag>
                        ) : (
                          <Tag color="blue">{currentUser.status || '正常'}</Tag>
                        )}
                        {isTenantAdmin ? (
                          <Tag color="geekblue">租户管理员</Tag>
                        ) : (
                          <Tag color="default">企业成员</Tag>
                        )}
                      </div>
                      <p className="mt-1 mb-0 text-xs text-slate-500 font-mono">
                        登录账号：{currentUser.username}
                      </p>
                    </div>
                  </div>
                </div>

                {/* 多部门与岗位任职卡片 */}
                <div className="rounded-xl border border-slate-200 p-4">
                  <div className="mb-3 flex items-center justify-between">
                    <Space size={6}>
                      <ApartmentOutlined className="text-blue-500" />
                      <span className="text-sm font-semibold text-slate-700">部门与岗位任职</span>
                      <Tag>{assignments.filter((a) => a.status === 'ACTIVE').length} 生效</Tag>
                    </Space>
                    <Space size={6}>
                      <span className="text-xs text-slate-500">显示历史</span>
                      <Switch
                        size="small"
                        checked={includeHistory}
                        onChange={(checked) => setIncludeHistory(checked)}
                      />
                    </Space>
                  </div>
                  <Spin spinning={assignmentsLoading || assignmentActionLoading}>
                    {assignments.length === 0 ? (
                      <div className="py-4 text-center text-xs text-slate-400">
                        暂未分配部门与岗位任职
                      </div>
                    ) : (
                      <div className="space-y-2">
                        {assignments.map((a) => {
                          const typeMeta = ASSIGNMENT_TYPE_TAG[a.assignmentType] ?? {
                            color: 'default',
                            label: a.assignmentType,
                          }
                          const deptName = deptNameMap.get(a.departmentId) ?? `部门 #${a.departmentId}`
                          const posName = a.positionId
                            ? posNameMap.get(a.positionId) ?? `岗位 #${a.positionId}`
                            : '未指定岗位'
                          const isActive = a.status === 'ACTIVE'
                          return (
                            <div
                              key={a.id}
                              className={`flex flex-wrap items-center justify-between gap-2 rounded-lg border px-3 py-2 ${
                                a.isPrimary && isActive
                                  ? 'border-amber-200 bg-amber-50/40'
                                  : isActive
                                    ? 'border-slate-200 bg-white'
                                    : 'border-slate-100 bg-slate-50 opacity-70'
                              }`}
                            >
                              <div className="space-y-0.5">
                                <div className="flex items-center gap-1.5 flex-wrap">
                                  <Tag color={typeMeta.color} className="!mr-0">
                                    {typeMeta.label}
                                  </Tag>
                                  <span className="font-medium text-slate-800">{deptName}</span>
                                  <Tag color="cyan" className="!mr-0">{posName}</Tag>
                                  {!isActive && (
                                    <Tag color="default" className="!mr-0">
                                      {a.status === 'REVOKED' ? '已解除' : '已到期'}
                                    </Tag>
                                  )}
                                </div>
                                {a.effectiveTo && (
                                  <div className="text-xs text-slate-400">
                                    有效期至：{dayjs(a.effectiveTo).format('YYYY-MM-DD HH:mm')}
                                  </div>
                                )}
                              </div>
                              {canEdit && isActive && (
                                <Space size={4}>
                                  {!a.isPrimary && (
                                    <Popconfirm
                                      title="设为主部门？"
                                      description="原主部门将自动降级为兼职部门。"
                                      onConfirm={() => void handleSetPrimary(a)}
                                      okText="确认切换"
                                      cancelText="取消"
                                    >
                                      <Button type="link" size="small" icon={<CrownOutlined />}>
                                        设为主部门
                                      </Button>
                                    </Popconfirm>
                                  )}
                                  <Popconfirm
                                    title="确认解除该任职？"
                                    description={
                                      a.isPrimary
                                        ? '如存在其他兼职/借调任职，须先切换新主部门后方可解除。'
                                        : '解除后将保留历史调岗记录。'
                                    }
                                    onConfirm={() => void handleRemoveAssignment(a)}
                                    okText="解除"
                                    cancelText="取消"
                                    okButtonProps={{ danger: true }}
                                  >
                                    <Button type="link" size="small" danger icon={<DeleteOutlined />}>
                                      解除
                                    </Button>
                                  </Popconfirm>
                                </Space>
                              )}
                            </div>
                          )
                        })}
                      </div>
                    )}
                  </Spin>
                </div>

                <Descriptions
                  title={<span className="text-sm font-semibold text-slate-700">账号基础信息</span>}
                  column={1}
                  bordered
                  size="small"
                >
                  <Descriptions.Item label="用户 ID">
                    <Typography.Text copyable className="font-mono text-xs">
                      {currentUser.userId}
                    </Typography.Text>
                  </Descriptions.Item>
                  <Descriptions.Item label="登录用户名">
                    <span className="font-medium text-slate-700">{currentUser.username}</span>
                  </Descriptions.Item>
                  <Descriptions.Item label="真实姓名">
                    {currentUser.realName ? (
                      <span className="text-slate-800 font-medium">{currentUser.realName}</span>
                    ) : (
                      <span className="text-slate-400">未设置</span>
                    )}
                  </Descriptions.Item>
                  <Descriptions.Item label="所属租户">
                    <Tag color={isCurrentTenantMember ? 'gold' : 'geekblue'}>
                      租户 {currentUser.tenantId}
                    </Tag>
                  </Descriptions.Item>
                  <Descriptions.Item label="账号状态">
                    {currentUser.status === 'ACTIVE' ? (
                      <Tag color="green">启用 (ACTIVE)</Tag>
                    ) : currentUser.status === 'DISABLED' ? (
                      <Tag color="red">停用 (DISABLED)</Tag>
                    ) : (
                      <Tag color="default">{currentUser.status || '-'}</Tag>
                    )}
                  </Descriptions.Item>
                  <Descriptions.Item label="已分配角色">
                    {rolesLoading ? (
                      <span className="text-xs text-slate-400">加载角色中...</span>
                    ) : userRoles.length > 0 ? (
                      <Space size={[4, 6]} wrap>
                        {userRoles.map((r) => (
                          <Tag key={r.id} color="geekblue">
                            {r.roleName} ({r.roleCode})
                          </Tag>
                        ))}
                      </Space>
                    ) : (
                      <span className="text-slate-400">暂无已分配角色</span>
                    )}
                  </Descriptions.Item>
                </Descriptions>

                <Descriptions
                  title={<span className="text-sm font-semibold text-slate-700">通讯联系方式</span>}
                  column={1}
                  bordered
                  size="small"
                >
                  <Descriptions.Item label="电子邮箱">
                    {currentUser.email ? (
                      <Space size={6}>
                        <MailOutlined className="text-slate-400" />
                        <span className="font-mono text-slate-700">{currentUser.email}</span>
                      </Space>
                    ) : (
                      <span className="text-slate-400">未绑定邮箱</span>
                    )}
                  </Descriptions.Item>
                  <Descriptions.Item label="联系电话">
                    {currentUser.phone ? (
                      <Space size={6}>
                        <PhoneOutlined className="text-slate-400" />
                        <span className="font-mono text-slate-700">{currentUser.phone}</span>
                      </Space>
                    ) : (
                      <span className="text-slate-400">未绑定手机号</span>
                    )}
                  </Descriptions.Item>
                </Descriptions>

                <Descriptions
                  title={<span className="text-sm font-semibold text-slate-700">安全与审计信息</span>}
                  column={1}
                  bordered
                  size="small"
                >
                  <Descriptions.Item label="创建时间">
                    <Space size={6}>
                      <CalendarOutlined className="text-slate-400" />
                      <span>
                        {currentUser.createdAt
                          ? dayjs(currentUser.createdAt).format('YYYY-MM-DD HH:mm:ss')
                          : '-'}
                      </span>
                    </Space>
                  </Descriptions.Item>
                  <Descriptions.Item label="最近更新">
                    <span>
                      {currentUser.updatedAt
                        ? dayjs(currentUser.updatedAt).format('YYYY-MM-DD HH:mm:ss')
                        : '暂无更新记录'}
                    </span>
                  </Descriptions.Item>
                </Descriptions>
              </div>
            ) : (
              <div>
                <div className="mb-4 rounded-xl bg-blue-50/50 p-3 text-xs text-slate-600 border border-blue-100/60">
                  修改真实姓名、通讯联系方式与多部门任职将单事务原子生效。用户名与所属租户不可直接变更。
                </div>
                <Form form={editForm} layout="vertical" className="pt-1" requiredMark={false}>
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <Form.Item label="用户 ID">
                      <Input value={currentUser.userId} disabled prefix={<IdcardOutlined className="text-slate-400" />} />
                    </Form.Item>
                    <Form.Item label="登录用户名">
                      <Input value={currentUser.username} disabled prefix={<UserOutlined className="text-slate-400" />} />
                    </Form.Item>
                  </div>
                  <Form.Item
                    name="realName"
                    label="真实姓名"
                    rules={[{ max: 64, message: '真实姓名长度不能超过 64 个字符' }]}
                  >
                    <Input placeholder="请输入真实姓名" maxLength={64} allowClear />
                  </Form.Item>
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <Form.Item
                      name="email"
                      label="电子邮箱"
                      rules={[
                        { type: 'email', message: '请输入格式合法的电子邮箱地址' },
                        { max: 128, message: '邮箱长度不能超过 128 个字符' },
                      ]}
                    >
                      <Input
                        placeholder="例如：name@example.com"
                        maxLength={128}
                        allowClear
                        prefix={<MailOutlined className="text-slate-400" />}
                      />
                    </Form.Item>
                    <Form.Item
                      name="phone"
                      label="手机号码"
                      rules={[
                        {
                          pattern: /^1[3-9]\d{9}$/,
                          message: '请输入正确的11位手机号码',
                        },
                      ]}
                    >
                      <Input
                        placeholder="例如：13800138000"
                        maxLength={32}
                        allowClear
                        prefix={<PhoneOutlined className="text-slate-400" />}
                      />
                    </Form.Item>
                  </div>

                  {renderAssignmentEditor(editForm)}
                </Form>
              </div>
            )}
          </div>
        ) : (
          <div className="py-12 text-center text-slate-400">
            暂无用户数据
          </div>
        )}
      </Spin>
    </Drawer>
  )
}

export default UserDrawer
