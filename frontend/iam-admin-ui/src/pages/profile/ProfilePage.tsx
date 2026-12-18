import {
  ApartmentOutlined,
  AuditOutlined,
  DesktopOutlined,
  DisconnectOutlined,
  KeyOutlined,
  LockOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  StopOutlined,
  UserOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Descriptions,
  Empty,
  Input,
  Modal,
  Popconfirm,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd'
import type { TableColumnsType } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  createServiceApiKey,
  disableTotp,
  enrollTotp,
  getTotpStatus,
  listServiceApiKeys,
  revokeServiceApiKey,
  verifyAndEnableTotp,
} from '@/api/auth/mfaAndApiKeys'
import type {
  CreatedServiceApiKey,
  ServiceApiKeyItem,
  TotpEnrollment,
  TotpStatus,
} from '@/api/auth/mfaAndApiKeys'
import { listSessions, revokeSession } from '@/api/auth/sessions'
import type { ActiveSession } from '@/api/auth/sessions'
import { resolveErrorMessage } from '@/api/client/errors'
import { listApprovalRequests } from '@/api/identity/approvals'
import { getUserRoles } from '@/api/identity/roles'
import { getUserDetail, listUserAssignments } from '@/api/identity/users'
import { useAuthStore } from '@/stores/auth'
import { MyMembershipsTab, OidcAndFederationTab } from '@/pages/profile/FederationAndMembershipTabs'
import type {
  PermissionApprovalRequestItem,
  RoleItem,
  UserAssignmentItem,
  UserDetail,
} from '@/types/identity'
import { dayjs } from '@/utils/dayjs'

const ASSIGNMENT_TYPE_LABEL: Record<string, { color: string; label: string }> = {
  PRIMARY: { color: 'blue', label: '主部门' },
  SECONDARY: { color: 'cyan', label: '兼职' },
  TEMPORARY: { color: 'gold', label: '借调' },
}

const APPROVAL_STATUS_COLOR: Record<string, string> = {
  PENDING: 'gold',
  IN_PROGRESS: 'processing',
  APPROVED: 'green',
  REJECTED: 'red',
  CANCELLED: 'default',
  RETURNED_FOR_REVISION: 'orange',
  GRANT_BLOCKED_SOD: 'magenta',
}

export default function ProfilePage() {
  const { message } = App.useApp()
  const navigate = useNavigate()
  const currentUser = useAuthStore((s) => s.user)

  const [loading, setLoading] = useState(false)
  const [detail, setDetail] = useState<UserDetail | null>(null)
  const [assignments, setAssignments] = useState<UserAssignmentItem[]>([])
  const [roles, setRoles] = useState<RoleItem[]>([])
  const [sessions, setSessions] = useState<ActiveSession[]>([])
  const [approvals, setApprovals] = useState<PermissionApprovalRequestItem[]>([])
  const [sessionsHint, setSessionsHint] = useState<string | null>(null)

  // DEF-169 Phase 1: TOTP Authenticator MFA state
  const [totpStatus, setTotpStatus] = useState<TotpStatus | null>(null)
  const [totpEnrollment, setTotpEnrollment] = useState<TotpEnrollment | null>(null)
  const [totpCode, setTotpCode] = useState('')
  const [totpSubmitting, setTotpSubmitting] = useState(false)

  // DEF-169 Phase 1: Service Account / Machine API Keys state
  const [apiKeys, setApiKeys] = useState<ServiceApiKeyItem[]>([])
  const [apiKeyName, setApiKeyName] = useState('')
  const [apiKeyScopes, setApiKeyScopes] = useState('iam:read')
  const [apiKeySubmitting, setApiKeySubmitting] = useState(false)
  const [createdApiKey, setCreatedApiKey] = useState<CreatedServiceApiKey | null>(null)

  const loadProfileData = useCallback(async () => {
    if (!currentUser?.userId || !currentUser?.tenantId) return
    setLoading(true)
    setSessionsHint(null)

    const [detailRes, assignRes, rolesRes, sessionsRes, approvalsRes, totpRes, apiKeysRes] = await Promise.allSettled([
      getUserDetail(currentUser.userId, currentUser.tenantId),
      listUserAssignments(currentUser.userId, currentUser.tenantId),
      getUserRoles(currentUser.userId, currentUser.tenantId),
      listSessions({ userId: currentUser.userId, page: 1, pageSize: 50 }),
      listApprovalRequests(currentUser.tenantId),
      getTotpStatus(),
      listServiceApiKeys(),
    ])

    if (detailRes.status === 'fulfilled') {
      setDetail(detailRes.value)
    }
    if (assignRes.status === 'fulfilled') {
      setAssignments(assignRes.value)
    } else if (detailRes.status === 'fulfilled' && detailRes.value.assignments) {
      setAssignments(detailRes.value.assignments)
    }
    if (rolesRes.status === 'fulfilled') {
      setRoles(rolesRes.value)
    }
    if (sessionsRes.status === 'fulfilled') {
      setSessions(sessionsRes.value.items ?? [])
    } else {
      setSessions([])
      setSessionsHint('当前账号暂无会话查询权限，如需查看或强制下线设备请联系租户管理员。')
    }
    if (approvalsRes.status === 'fulfilled') {
      setApprovals(
        (approvalsRes.value ?? []).filter(
          (item) => String(item.applicantUserId) === String(currentUser.userId),
        ),
      )
    }
    if (totpRes.status === 'fulfilled') {
      setTotpStatus(totpRes.value)
    }
    if (apiKeysRes.status === 'fulfilled') {
      setApiKeys(apiKeysRes.value)
    }

    setLoading(false)
  }, [currentUser?.tenantId, currentUser?.userId])

  useEffect(() => {
    void loadProfileData()
  }, [loadProfileData])

  const handleRevokeSession = async (session: ActiveSession) => {
    try {
      await revokeSession(session.sessionId, 'USER_SELF_SERVICE_REVOKE')
      message.success('已下线该设备会话')
      void loadProfileData()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const handleEnrollTotp = async () => {
    setTotpSubmitting(true)
    try {
      const label = detail?.email || detail?.username || currentUser?.displayName || currentUser?.userId
      const res = await enrollTotp(label)
      setTotpEnrollment(res)
      setTotpCode('')
      message.success('已生成 TOTP 密钥，请使用验证器 App 绑定后输入 6 位动态码完成启用')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setTotpSubmitting(false)
    }
  }

  const handleEnableTotp = async () => {
    if (!totpCode.trim()) {
      message.warning('请输入验证器生成的 6 位数字验证码')
      return
    }
    setTotpSubmitting(true)
    try {
      const st = await verifyAndEnableTotp(totpCode.trim())
      setTotpStatus(st)
      setTotpEnrollment(null)
      setTotpCode('')
      message.success('TOTP 双因素认证已启用')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setTotpSubmitting(false)
    }
  }

  const handleDisableTotp = async () => {
    if (!totpCode.trim()) {
      message.warning('停用 TOTP 须先输入当前有效的 6 位动态验证码')
      return
    }
    setTotpSubmitting(true)
    try {
      const st = await disableTotp(totpCode.trim())
      setTotpStatus(st)
      setTotpCode('')
      message.success('TOTP 双因素认证已停用')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setTotpSubmitting(false)
    }
  }

  const handleCreateApiKey = async () => {
    if (!apiKeyName.trim()) {
      message.warning('请输入 API 密钥名称')
      return
    }
    setApiKeySubmitting(true)
    try {
      const scopes = apiKeyScopes
        .split(/[,\s]+/)
        .map((s) => s.trim())
        .filter(Boolean)
      const created = await createServiceApiKey({ keyName: apiKeyName.trim(), scopes })
      setCreatedApiKey(created)
      setApiKeyName('')
      message.success('API 密钥已签发，请立即复制保存（明文仅展示本次）')
      void loadProfileData()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setApiKeySubmitting(false)
    }
  }

  const handleRevokeApiKey = async (keyId: string) => {
    try {
      await revokeServiceApiKey(keyId)
      message.success('API 密钥已吊销')
      void loadProfileData()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const assignmentColumns: TableColumnsType<UserAssignmentItem> = [
    {
      title: '任职类型',
      dataIndex: 'assignmentType',
      width: 110,
      render: (val: string) => {
        const meta = ASSIGNMENT_TYPE_LABEL[val] ?? { color: 'default', label: val }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '部门 ID',
      dataIndex: 'departmentId',
      render: (val: string) => <Typography.Text copyable>{val}</Typography.Text>,
    },
    {
      title: '岗位 ID',
      dataIndex: 'positionId',
      render: (val?: string | null) => val || <span className="text-slate-300">—</span>,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (val: string) => <Tag color={val === 'ACTIVE' ? 'green' : 'default'}>{val}</Tag>,
    },
    {
      title: '生效周期',
      key: 'period',
      render: (_, record) =>
        `${dayjs(record.effectiveFrom).format('YYYY-MM-DD')} ~ ${
          record.effectiveTo ? dayjs(record.effectiveTo).format('YYYY-MM-DD') : '长期'
        }`,
    },
  ]

  const roleColumns: TableColumnsType<RoleItem> = [
    {
      title: '角色编码',
      dataIndex: 'roleCode',
      render: (v: string) => <Tag color="blue">{v}</Tag>,
    },
    { title: '角色名称', dataIndex: 'roleName' },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (v: string) => <Tag color={v === 'ACTIVE' ? 'green' : 'red'}>{v}</Tag>,
    },
    {
      title: '描述',
      dataIndex: 'description',
      render: (v?: string | null) => v || '—',
    },
  ]

  const sessionColumns: TableColumnsType<ActiveSession> = [
    {
      title: '会话 ID',
      dataIndex: 'sessionId',
      render: (v: string) => (
        <Space>
          <Typography.Text copyable className="font-mono text-xs">
            {v}
          </Typography.Text>
          {currentUser?.sessionId === v && <Tag color="blue">当前会话</Tag>}
        </Space>
      ),
    },
    { title: '设备类型', dataIndex: 'deviceType', width: 100 },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (v: string) => (
        <Tag color={v === 'ACTIVE' ? 'green' : v === 'REVOKED' ? 'red' : 'default'}>{v}</Tag>
      ),
    },
    {
      title: '最近活跃',
      dataIndex: 'lastAccessAt',
      render: (v?: string) => (v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '—'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 110,
      render: (_, record) => {
        if (record.status !== 'ACTIVE' || record.sessionId === currentUser?.sessionId) {
          return <span className="text-xs text-slate-300">—</span>
        }
        return (
          <Popconfirm
            title="强制下线该设备？"
            description="下线后该会话需要重新登录。"
            onConfirm={() => void handleRevokeSession(record)}
            okText="确认下线"
            cancelText="取消"
            okButtonProps={{ danger: true }}
          >
            <Button type="link" size="small" danger icon={<DisconnectOutlined />}>
              下线
            </Button>
          </Popconfirm>
        )
      },
    },
  ]

  const approvalColumns: TableColumnsType<PermissionApprovalRequestItem> = [
    {
      title: '申请单 ID',
      dataIndex: 'id',
      render: (v: string) => <Typography.Text copyable className="font-mono text-xs">{v}</Typography.Text>,
    },
    { title: '申请类型', dataIndex: 'requestType', render: (v: string) => <Tag>{v}</Tag> },
    { title: '目标权限/角色', dataIndex: 'targetName' },
    { title: '有效时长(h)', dataIndex: 'durationHours', width: 110 },
    {
      title: '状态',
      dataIndex: 'status',
      width: 130,
      render: (v: string) => <Tag color={APPROVAL_STATUS_COLOR[v] ?? 'default'}>{v}</Tag>,
    },
    {
      title: '提交时间',
      dataIndex: 'createdAt',
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl bg-white px-6 py-5 shadow-sm">
        <div className="flex items-center gap-4">
          <span className="flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-500 to-blue-500 text-white">
            <UserOutlined className="text-xl" />
          </span>
          <div>
            <h1 className="text-xl font-semibold text-slate-800">个人中心（员工自助门户）</h1>
            <p className="mt-0.5 text-sm text-slate-400">
              查看个人身份资料、多部门任职关系、已授角色、活跃设备会话与权限申请记录
            </p>
          </div>
        </div>
        <Space>
          <Button icon={<ReloadOutlined />} loading={loading} onClick={() => void loadProfileData()}>
            刷新信息
          </Button>
          <Button type="primary" onClick={() => navigate('/identity/approvals')}>
            发起权限申请
          </Button>
        </Space>
      </div>

      <Card className="rounded-2xl">
        <Tabs
          items={[
            {
              key: 'identity',
              label: (
                <Space size={6}>
                  <ApartmentOutlined />
                  <span>个人资料与多部门任职</span>
                </Space>
              ),
              children: (
                <div className="space-y-5 pt-2">
                  <Descriptions bordered size="small" column={{ xs: 1, sm: 2, md: 3 }}>
                    <Descriptions.Item label="用户 ID">
                      <Typography.Text copyable>{currentUser?.userId ?? '—'}</Typography.Text>
                    </Descriptions.Item>
                    <Descriptions.Item label="所属租户">
                      <Tag color="blue">{currentUser?.tenantCode ?? currentUser?.tenantId ?? '—'}</Tag>
                    </Descriptions.Item>
                    <Descriptions.Item label="账号状态">
                      <Tag color={detail?.status === 'ACTIVE' ? 'green' : 'default'}>
                        {detail?.status ?? 'ACTIVE'}
                      </Tag>
                    </Descriptions.Item>
                    <Descriptions.Item label="用户名">{detail?.username ?? currentUser?.displayName ?? '—'}</Descriptions.Item>
                    <Descriptions.Item label="真实姓名">{detail?.realName || '—'}</Descriptions.Item>
                    <Descriptions.Item label="工作邮箱">{detail?.email || '—'}</Descriptions.Item>
                    <Descriptions.Item label="手机号">{detail?.phone || '—'}</Descriptions.Item>
                    <Descriptions.Item label="当前会话 ID" span={2}>
                      <Typography.Text copyable className="font-mono text-xs">
                        {currentUser?.sessionId ?? '—'}
                      </Typography.Text>
                    </Descriptions.Item>
                  </Descriptions>

                  <div>
                    <div className="mb-2 text-sm font-medium text-slate-700">我的生效部门与岗位任职</div>
                    <Table<UserAssignmentItem>
                      rowKey="id"
                      size="small"
                      loading={loading}
                      columns={assignmentColumns}
                      dataSource={assignments}
                      pagination={false}
                      locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无任职记录" /> }}
                    />
                  </div>
                </div>
              ),
            },
            {
              key: 'roles',
              label: (
                <Space size={6}>
                  <SafetyCertificateOutlined />
                  <span>我的有效角色 ({roles.length})</span>
                </Space>
              ),
              children: (
                <Table<RoleItem>
                  rowKey="id"
                  size="small"
                  loading={loading}
                  columns={roleColumns}
                  dataSource={roles}
                  pagination={false}
                  locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂未绑定角色" /> }}
                />
              ),
            },
            {
              key: 'sessions',
              label: (
                <Space size={6}>
                  <DesktopOutlined />
                  <span>我的在线设备与会话</span>
                </Space>
              ),
              children: (
                <div className="space-y-3 pt-1">
                  {sessionsHint && <Alert type="info" showIcon message={sessionsHint} />}
                  <Table<ActiveSession>
                    rowKey="sessionId"
                    size="small"
                    loading={loading}
                    columns={sessionColumns}
                    dataSource={sessions}
                    pagination={{ pageSize: 10 }}
                    locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无会话记录" /> }}
                  />
                </div>
              ),
            },
            {
              key: 'approvals',
              label: (
                <Space size={6}>
                  <AuditOutlined />
                  <span>我的权限申请 ({approvals.length})</span>
                </Space>
              ),
              children: (
                <Table<PermissionApprovalRequestItem>
                  rowKey="id"
                  size="small"
                  loading={loading}
                  columns={approvalColumns}
                  dataSource={approvals}
                  pagination={{ pageSize: 10 }}
                  locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无本人发起的权限申请" /> }}
                />
              ),
            },
            {
              key: 'totp',
              label: (
                <Space size={6}>
                  <LockOutlined />
                  <span>双因素认证（TOTP）</span>
                </Space>
              ),
              children: (
                <div className="space-y-4 pt-2 max-w-2xl">
                  <Alert
                    type={totpStatus?.enabled ? 'success' : 'info'}
                    showIcon
                    message={
                      totpStatus?.enabled
                        ? 'TOTP 动态口令验证器已启用（RFC 6238，30 秒步长防重放）'
                        : '尚未启用 TOTP 双因素认证，建议绑定 Google / Microsoft Authenticator 提升账号安全等级'
                    }
                  />
                  {!totpStatus?.enabled ? (
                    <div className="space-y-4">
                      <Button
                        type="primary"
                        icon={<LockOutlined />}
                        loading={totpSubmitting}
                        onClick={() => void handleEnrollTotp()}
                      >
                        {totpEnrollment ? '重新生成绑定密钥' : '开始绑定 TOTP 验证器'}
                      </Button>
                      {totpEnrollment && (
                        <Card size="small" title="验证器绑定凭据">
                          <div className="space-y-3">
                            <div>
                              <div className="text-xs text-slate-500 mb-1">Base32 密钥（手动输入验证器）</div>
                              <Typography.Text copyable className="font-mono text-sm font-semibold">
                                {totpEnrollment.secretBase32}
                              </Typography.Text>
                            </div>
                            <div>
                              <div className="text-xs text-slate-500 mb-1">otpauth:// 绑定 URI</div>
                              <Typography.Text copyable className="font-mono text-xs break-all">
                                {totpEnrollment.otpauthUri}
                              </Typography.Text>
                            </div>
                            <Space>
                              <Input
                                placeholder="输入 6 位动态验证码"
                                maxLength={6}
                                value={totpCode}
                                onChange={(e) => setTotpCode(e.target.value)}
                                style={{ width: 200 }}
                              />
                              <Button
                                type="primary"
                                loading={totpSubmitting}
                                onClick={() => void handleEnableTotp()}
                              >
                                验证并启用
                              </Button>
                            </Space>
                          </div>
                        </Card>
                      )}
                    </div>
                  ) : (
                    <Card size="small" title="停用 TOTP 双因素认证">
                      <Space>
                        <Input
                          placeholder="输入当前 6 位动态验证码"
                          maxLength={6}
                          value={totpCode}
                          onChange={(e) => setTotpCode(e.target.value)}
                          style={{ width: 220 }}
                        />
                        <Button danger loading={totpSubmitting} onClick={() => void handleDisableTotp()}>
                          验证并停用
                        </Button>
                      </Space>
                    </Card>
                  )}
                </div>
              ),
            },
            {
              key: 'api-keys',
              label: (
                <Space size={6}>
                  <KeyOutlined />
                  <span>API 密钥（机器身份）</span>
                </Space>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <Space wrap>
                    <Input
                      placeholder="密钥名称（如 ci-sync-bot）"
                      value={apiKeyName}
                      onChange={(e) => setApiKeyName(e.target.value)}
                      style={{ width: 220 }}
                    />
                    <Input
                      placeholder="Scopes（逗号分隔，如 iam:read,scim:write）"
                      value={apiKeyScopes}
                      onChange={(e) => setApiKeyScopes(e.target.value)}
                      style={{ width: 280 }}
                    />
                    <Button
                      type="primary"
                      icon={<PlusOutlined />}
                      loading={apiKeySubmitting}
                      onClick={() => void handleCreateApiKey()}
                    >
                      签发 API 密钥
                    </Button>
                  </Space>
                  <Table<ServiceApiKeyItem>
                    rowKey="id"
                    size="small"
                    dataSource={apiKeys}
                    pagination={{ pageSize: 10 }}
                    columns={[
                      { title: '名称', dataIndex: 'keyName' },
                      {
                        title: '前缀',
                        dataIndex: 'keyPrefix',
                        render: (v: string) => <Tag className="font-mono">{v}_***</Tag>,
                      },
                      { title: '作用域', dataIndex: 'scopesJson', render: (v?: string | null) => v || '[]' },
                      {
                        title: '状态',
                        dataIndex: 'status',
                        width: 100,
                        render: (v: string) => <Tag color={v === 'ACTIVE' ? 'green' : 'red'}>{v}</Tag>,
                      },
                      {
                        title: '创建时间',
                        dataIndex: 'createdAt',
                        render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
                      },
                      {
                        title: '操作',
                        key: 'act',
                        width: 90,
                        render: (_, item) =>
                          item.status === 'ACTIVE' ? (
                            <Popconfirm
                              title="吊销此 API 密钥？"
                              okButtonProps={{ danger: true }}
                              onConfirm={() => void handleRevokeApiKey(item.id)}
                            >
                              <Button type="link" size="small" danger icon={<StopOutlined />}>
                                吊销
                              </Button>
                            </Popconfirm>
                          ) : (
                            '—'
                          ),
                      },
                    ]}
                    locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无服务 API 密钥" /> }}
                  />
                </div>
              ),
            },
            {
              key: 'memberships',
              label: '跨租户归属',
              children: <MyMembershipsTab />,
            },
            {
              key: 'oidc-federation',
              label: 'OIDC / SSO 与外部身份源',
              children: <OidcAndFederationTab />,
            },
          ]}
        />
      </Card>

      <Modal
        title="API 密钥签发成功（明文仅展示本次）"
        open={Boolean(createdApiKey)}
        onOk={() => setCreatedApiKey(null)}
        onCancel={() => setCreatedApiKey(null)}
        footer={[
          <Button key="ok" type="primary" onClick={() => setCreatedApiKey(null)}>
            我已妥善保存
          </Button>,
        ]}
      >
        {createdApiKey && (
          <div className="space-y-3 py-2">
            <Alert
              type="warning"
              showIcon
              message="服务端仅存储该密钥的 SHA-256 哈希，关闭窗口后将无法再次查看明文。"
            />
            <div className="rounded-xl bg-slate-100 p-3 border border-slate-200 break-all">
              <Typography.Text copyable className="font-mono text-xs font-bold text-blue-700">
                {createdApiKey.plaintextKey}
              </Typography.Text>
            </div>
          </div>
        )}
      </Modal>
    </div>
  )
}
