import {
  CheckCircleOutlined,
  ExperimentOutlined,
  PlusOutlined,
  QuestionCircleOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  StopOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Empty,
  Form,
  Input,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Timeline,
  Typography,
} from 'antd'
import type { TableColumnsType } from 'antd'
import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  closeCertificationCampaign,
  createCertificationCampaign,
  decideCertificationItem,
  listCertificationCampaigns,
  listCertificationItems,
} from '@/api/authorization/certifications'
import type {
  AccessCertificationCampaign,
  AccessCertificationItem,
} from '@/api/authorization/certifications'
import { explainDecision, simulateAuthorization } from '@/api/authorization/explain'
import { ApiError, resolveErrorMessage } from '@/api/client/errors'
import { getPermissionCatalog } from '@/api/identity/roles'
import { listUsers } from '@/api/identity/users'
import type {
  AuthorizationDecision,
  ExplainResponse,
  SimulateAuthorizationResponse,
} from '@/types/authorization'
import type { PermissionCatalogEntry, UserDetail } from '@/types/identity'
import { cn } from '@/utils/cn'
import { dayjs } from '@/utils/dayjs'

interface RecentQuery {
  decisionId: string
  decision: AuthorizationDecision
  reasonCode: string
  evaluatedAt: string
  queriedAt: string
  source: '仿真' | '查询'
}

interface QueryFormValues {
  decisionId: string
}

interface SimulateFormValues {
  subjectId: string
  resourceCode: string
  operationCode: string
  resourceInstanceId?: string
  contextJson?: string
}

const POSITIVE_ID_RULE = { pattern: /^[1-9]\d{0,18}$/, message: '必须为正整数 ID' }

export default function ExplainPage() {
  const { message } = App.useApp()
  const [activeTab, setActiveTab] = useState<'simulate' | 'explain' | 'certification'>('simulate')

  const [queryForm] = Form.useForm<QueryFormValues>()
  const [simForm] = Form.useForm<SimulateFormValues>()

  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState<ExplainResponse | null>(null)
  const [notFound, setNotFound] = useState(false)
  const [recent, setRecent] = useState<RecentQuery[]>([])

  const [simLoading, setSimLoading] = useState(false)
  const [simResult, setSimResult] = useState<SimulateAuthorizationResponse | null>(null)
  const [users, setUsers] = useState<UserDetail[]>([])
  const [catalog, setCatalog] = useState<PermissionCatalogEntry[]>([])

  // DEF-176 ③: Access Certification Campaigns state
  const [campaigns, setCampaigns] = useState<AccessCertificationCampaign[]>([])
  const [selectedCampaignId, setSelectedCampaignId] = useState<string | null>(null)
  const [certItems, setCertItems] = useState<AccessCertificationItem[]>([])
  const [certLoading, setCertLoading] = useState(false)
  const [newCampaignName, setNewCampaignName] = useState('')

  const loadCampaigns = useCallback(async () => {
    setCertLoading(true)
    try {
      const list = await listCertificationCampaigns()
      setCampaigns(list)
    } catch {
      // ignore if user lacks certification read permission
    } finally {
      setCertLoading(false)
    }
  }, [])

  const loadCampaignItems = useCallback(
    async (campaignId: string) => {
      setSelectedCampaignId(campaignId)
      setCertLoading(true)
      try {
        const items = await listCertificationItems(campaignId)
        setCertItems(items)
      } catch (err) {
        message.error(resolveErrorMessage(err))
      } finally {
        setCertLoading(false)
      }
    },
    [message],
  )

  useEffect(() => {
    if (activeTab === 'certification') {
      void loadCampaigns()
    }
  }, [activeTab, loadCampaigns])

  const handleCreateCampaign = async () => {
    if (!newCampaignName.trim()) {
      message.warning('请输入访问认证活动名称（例如：2026 Q4 季度权限复核）')
      return
    }
    setCertLoading(true)
    try {
      const created = await createCertificationCampaign({ campaignName: newCampaignName.trim() })
      setNewCampaignName('')
      message.success(`访问认证活动已创建，已快照 ${created.itemCount} 条有效角色权限`)
      await loadCampaigns()
      await loadCampaignItems(created.campaign.id)
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setCertLoading(false)
    }
  }

  const handleDecideCertItem = async (item: AccessCertificationItem, decision: 'KEEP' | 'REVOKE') => {
    try {
      await decideCertificationItem(item.campaignId, item.id, decision)
      message.success(decision === 'REVOKE' ? '已回收该权限并立即刷新授权缓存' : '已确认保留该权限')
      await loadCampaignItems(item.campaignId)
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const handleCloseCampaign = async (campaignId: string) => {
    try {
      await closeCertificationCampaign(campaignId)
      message.success('访问认证活动已归档关闭')
      await loadCampaigns()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  useEffect(() => {
    let cancelled = false
    Promise.allSettled([listUsers({ page: 1, size: 100 }), getPermissionCatalog()]).then(
      ([usersRes, catalogRes]) => {
        if (cancelled) return
        if (usersRes.status === 'fulfilled') {
          setUsers(usersRes.value.records ?? [])
        }
        if (catalogRes.status === 'fulfilled') {
          setCatalog(catalogRes.value ?? [])
        }
      },
    )
    return () => {
      cancelled = true
    }
  }, [])

  const resourceOptions = useMemo(() => {
    const map = new Map<string, string>()
    for (const item of catalog) {
      if (!map.has(item.resourceCode)) {
        map.set(item.resourceCode, item.resourceName || item.resourceCode)
      }
    }
    return Array.from(map.entries()).map(([code, name]) => ({
      value: code,
      label: `${name} (${code})`,
    }))
  }, [catalog])

  const selectedResourceCode = Form.useWatch('resourceCode', simForm)

  const operationOptions = useMemo(() => {
    const filtered = selectedResourceCode
      ? catalog.filter((item) => item.resourceCode === selectedResourceCode)
      : catalog
    const map = new Map<string, string>()
    for (const item of filtered) {
      if (!map.has(item.operationCode)) {
        map.set(item.operationCode, item.operationName || item.operationCode)
      }
    }
    return Array.from(map.entries()).map(([code, name]) => ({
      value: code,
      label: `${name} (${code})`,
    }))
  }, [catalog, selectedResourceCode])

  const recordRecent = (entry: Omit<RecentQuery, 'queriedAt'>) => {
    setRecent((prev) =>
      [
        {
          ...entry,
          queriedAt: dayjs().format('YYYY-MM-DD HH:mm:ss'),
        },
        ...prev.filter((item) => item.decisionId !== entry.decisionId),
      ].slice(0, 20),
    )
  }

  const handleSimulate = async (values: SimulateFormValues) => {
    let parsedContext: Record<string, unknown> | undefined
    const rawContext = values.contextJson?.trim()
    if (rawContext) {
      try {
        const obj = JSON.parse(rawContext) as unknown
        if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
          message.error('上下文属性必须为 JSON 对象，例如 {"deptId": 100}')
          return
        }
        parsedContext = obj as Record<string, unknown>
      } catch {
        message.error('上下文属性 JSON 格式无效，请检查语法')
        return
      }
    }

    setSimLoading(true)
    try {
      const res = await simulateAuthorization({
        subjectId: values.subjectId.trim(),
        resourceCode: values.resourceCode.trim(),
        operationCode: values.operationCode.trim(),
        resourceInstanceId: values.resourceInstanceId?.trim() || null,
        context: parsedContext,
      })
      setSimResult(res)
      recordRecent({
        decisionId: res.decisionId,
        decision: res.decision,
        reasonCode: res.reasonCode,
        evaluatedAt: res.evaluatedAt,
        source: '仿真',
      })
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setSimLoading(false)
    }
  }

  const handleQuery = async (values: QueryFormValues) => {
    const decisionId = values.decisionId.trim()
    if (!decisionId) return
    setLoading(true)
    try {
      const res = await explainDecision(decisionId)
      setResult(res)
      setNotFound(false)
      recordRecent({
        decisionId: res.decisionId,
        decision: res.decision,
        reasonCode: res.reasonCode,
        evaluatedAt: res.evaluatedAt,
        source: '查询',
      })
    } catch (error) {
      if (error instanceof ApiError && (error.code === 'IAM_AUTHZ_DECISION_NOT_FOUND' || error.status === 404)) {
        setResult(null)
        setNotFound(true)
      } else {
        message.error(resolveErrorMessage(error))
      }
    } finally {
      setLoading(false)
    }
  }

  const handleRequery = (decisionId: string) => {
    setActiveTab('explain')
    queryForm.setFieldsValue({ decisionId })
    void handleQuery({ decisionId })
  }

  const recentColumns: TableColumnsType<RecentQuery> = [
    {
      title: '决策 ID',
      dataIndex: 'decisionId',
      render: (v: string) => <Typography.Text copyable={{ text: v }}>{v}</Typography.Text>,
    },
    {
      title: '来源',
      dataIndex: 'source',
      width: 80,
      render: (v: RecentQuery['source']) => (
        <Tag color={v === '仿真' ? 'purple' : 'blue'}>{v}</Tag>
      ),
    },
    {
      title: '结论',
      dataIndex: 'decision',
      render: (v: AuthorizationDecision) => (
        <Tag color={v === 'ALLOW' ? 'green' : 'red'}>{v}</Tag>
      ),
    },
    { title: '原因码', dataIndex: 'reasonCode' },
    {
      title: '评估时间',
      dataIndex: 'evaluatedAt',
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
    { title: '查询时间', dataIndex: 'queriedAt' },
    {
      title: '操作',
      key: 'actions',
      render: (_, record) => (
        <Button type="link" size="small" onClick={() => handleRequery(record.decisionId)}>
          查看解释
        </Button>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl bg-white px-6 py-5 shadow-sm">
        <div className="flex items-center gap-4">
          <span className="flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br from-sky-500 to-cyan-400 text-white">
            <QuestionCircleOutlined className="text-xl" />
          </span>
          <div>
            <h1 className="text-xl font-semibold text-slate-800">授权决策与在线模拟器</h1>
            <p className="mt-0.5 text-sm text-slate-400">
              事前仿真试算主体对资源/操作的真实授权结论与义务，或按决策 ID 查询脱敏评估步骤
            </p>
          </div>
        </div>
      </div>

      <Card className="rounded-2xl">
        <Tabs
          activeKey={activeTab}
          onChange={(k) => setActiveTab(k as 'simulate' | 'explain')}
          items={[
            {
              key: 'simulate',
              label: (
                <Space size={6}>
                  <ExperimentOutlined />
                  <span>在线授权模拟器（Policy Simulator）</span>
                </Space>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <Alert
                    type="info"
                    showIcon
                    message="实时策略仿真（DEF-181）"
                    description="直接调用服务端授权判定引擎（RBAC + 团队角色 + 资源分享 + ABAC + 数据范围/字段脱敏），无需等待业务侧吐出历史 decisionId。"
                  />
                  <Form<SimulateFormValues>
                    form={simForm}
                    layout="vertical"
                    onFinish={handleSimulate}
                  >
                    <div className="grid grid-cols-1 gap-x-4 md:grid-cols-3">
                      <Form.Item
                        name="subjectId"
                        label="测试主体（用户）"
                        rules={[{ required: true, message: '请选择或输入用户 ID' }, POSITIVE_ID_RULE]}
                      >
                        {users.length > 0 ? (
                          <Select
                            showSearch
                            optionFilterProp="label"
                            placeholder="选择租户用户"
                            options={users.map((u) => ({
                              value: u.userId,
                              label: `${u.realName || u.username} (${u.username} · #${u.userId})`,
                            }))}
                          />
                        ) : (
                          <Input placeholder="输入正整数用户 ID" />
                        )}
                      </Form.Item>

                      <Form.Item
                        name="resourceCode"
                        label="资源编码（resourceCode）"
                        rules={[{ required: true, message: '请选择或输入资源编码' }]}
                      >
                        {resourceOptions.length > 0 ? (
                          <Select
                            showSearch
                            optionFilterProp="label"
                            placeholder="选择资源编码"
                            options={resourceOptions}
                            onChange={() => simForm.setFieldValue('operationCode', undefined)}
                          />
                        ) : (
                          <Input placeholder="例如：user / role / share" />
                        )}
                      </Form.Item>

                      <Form.Item
                        name="operationCode"
                        label="操作编码（operationCode）"
                        rules={[{ required: true, message: '请选择或输入操作编码' }]}
                      >
                        {operationOptions.length > 0 ? (
                          <Select
                            showSearch
                            optionFilterProp="label"
                            placeholder="选择操作编码"
                            options={operationOptions}
                          />
                        ) : (
                          <Input placeholder="例如：read / create / update" />
                        )}
                      </Form.Item>
                    </div>

                    <div className="grid grid-cols-1 gap-x-4 md:grid-cols-2">
                      <Form.Item name="resourceInstanceId" label="资源实例标识（可选，用于分享/实例级校验）">
                        <Input placeholder="例如：order:20260923-001" allowClear />
                      </Form.Item>
                      <Form.Item
                        name="contextJson"
                        label="上下文属性 JSON（可选，用于 ABAC / 团队角色）"
                      >
                        <Input
                          placeholder='例如：{"deptId": 100, "teamIds": [201]}'
                          allowClear
                        />
                      </Form.Item>
                    </div>

                    <Space>
                      <Button
                        type="primary"
                        htmlType="submit"
                        icon={<ExperimentOutlined />}
                        loading={simLoading}
                      >
                        执行授权仿真
                      </Button>
                      <Button
                        icon={<ReloadOutlined />}
                        onClick={() => {
                          simForm.resetFields()
                          setSimResult(null)
                        }}
                      >
                        重置
                      </Button>
                    </Space>
                  </Form>

                  {simResult && (
                    <Card
                      size="small"
                      title="仿真判定结果"
                      className="rounded-xl bg-slate-50/60"
                      extra={
                        <Space>
                          <Typography.Text copyable={{ text: simResult.decisionId }} className="text-xs">
                            决策 ID：{simResult.decisionId}
                          </Typography.Text>
                          <Button
                            type="link"
                            size="small"
                            onClick={() => handleRequery(simResult.decisionId)}
                          >
                            查历史解释
                          </Button>
                        </Space>
                      }
                    >
                      <div className="flex flex-wrap items-center gap-3">
                        <span
                          className={cn(
                            'inline-flex items-center rounded-full px-5 py-1 text-base font-bold',
                            simResult.decision === 'ALLOW'
                              ? 'bg-emerald-50 text-emerald-600'
                              : 'bg-rose-50 text-rose-600',
                          )}
                        >
                          {simResult.decision}
                        </span>
                        <Tag color="geekblue">{simResult.reasonCode}</Tag>
                        <Tag color="purple">权限版本 v{simResult.permissionVersion}</Tag>
                        <span className="text-xs text-slate-400">
                          评估时间：{dayjs(simResult.evaluatedAt).format('YYYY-MM-DD HH:mm:ss')}
                        </span>
                      </div>

                      {simResult.matchedGrantIds.length > 0 && (
                        <div className="mt-3 flex flex-wrap items-center gap-1.5 text-xs">
                          <span className="text-slate-500">命中授权 ID：</span>
                          {simResult.matchedGrantIds.map((id) => (
                            <Tag key={id} color="green" className="font-mono">
                              #{id}
                            </Tag>
                          ))}
                        </div>
                      )}

                      {simResult.sanitizedSteps.length > 0 && (
                        <Timeline
                          className="mt-4"
                          items={simResult.sanitizedSteps.map((step) => ({
                            children: <span className="font-mono text-xs text-slate-600">{step}</span>,
                          }))}
                        />
                      )}

                      {Object.keys(simResult.obligations).length > 0 && (
                        <div className="mt-3">
                          <div className="mb-1 text-xs font-medium text-slate-600">
                            返回义务（数据范围 / 字段策略 / 脱敏规则）：
                          </div>
                          <pre className="max-h-56 overflow-auto rounded-lg bg-slate-900 p-3 text-xs text-slate-100">
                            {JSON.stringify(simResult.obligations, null, 2)}
                          </pre>
                        </div>
                      )}
                    </Card>
                  )}
                </div>
              ),
            },
            {
              key: 'explain',
              label: (
                <Space size={6}>
                  <SearchOutlined />
                  <span>按决策 ID 查询历史解释</span>
                </Space>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <Form<QueryFormValues> form={queryForm} layout="inline" onFinish={handleQuery}>
                    <Form.Item
                      name="decisionId"
                      label="决策 ID"
                      rules={[
                        { required: true, message: '请输入决策 ID' },
                        POSITIVE_ID_RULE,
                      ]}
                    >
                      <Input placeholder="请输入决策 ID" className="w-64" allowClear />
                    </Form.Item>
                    <Form.Item>
                      <Button
                        type="primary"
                        htmlType="submit"
                        className="font-medium"
                        icon={<SearchOutlined />}
                        loading={loading}
                      >
                        查询
                      </Button>
                    </Form.Item>
                  </Form>

                  {result && (
                    <Card
                      size="small"
                      title="决策解释结果"
                      className="rounded-xl bg-slate-50/60"
                      extra={
                        <Typography.Text copyable={{ text: result.decisionId }}>
                          决策 ID：{result.decisionId}
                        </Typography.Text>
                      }
                    >
                      <div className="flex flex-wrap items-center gap-4">
                        <span
                          className={cn(
                            'inline-flex items-center rounded-full px-5 py-1.5 text-base font-bold',
                            result.decision === 'ALLOW'
                              ? 'bg-emerald-50 text-emerald-600'
                              : 'bg-rose-50 text-rose-600',
                          )}
                        >
                          {result.decision}
                        </span>
                        <Tag color="geekblue" className="!text-xs">
                          {result.reasonCode}
                        </Tag>
                        <span className="text-sm text-slate-400">
                          评估时间：{dayjs(result.evaluatedAt).format('YYYY-MM-DD HH:mm:ss')}
                        </span>
                      </div>
                      {result.sanitizedSteps.length > 0 ? (
                        <Timeline
                          className="mt-6"
                          items={result.sanitizedSteps.map((step) => ({
                            children: <span className="text-sm text-slate-600">{step}</span>,
                          }))}
                        />
                      ) : (
                        <div className="mt-4 text-sm text-slate-400">该决策暂无脱敏评估步骤</div>
                      )}
                    </Card>
                  )}

                  {notFound && (
                    <Empty
                      image={Empty.PRESENTED_IMAGE_SIMPLE}
                      description={
                        <div className="space-y-1">
                          <div className="text-sm font-medium text-slate-600">未找到该决策的解释记录</div>
                          <div className="text-xs text-slate-400">
                            决策记录可能已归档或尚未产生，请确认决策 ID 是否正确（404 ·
                            IAM_AUTHZ_DECISION_NOT_FOUND）
                          </div>
                        </div>
                      }
                    >
                      <Button icon={<ReloadOutlined />} onClick={() => queryForm.resetFields()}>
                        清空重填
                      </Button>
                    </Empty>
                  )}
                </div>
              ),
            },
            {
              key: 'certification',
              label: (
                <Space size={6}>
                  <SafetyCertificateOutlined />
                  <span>定期访问认证</span>
                </Space>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <Alert
                    type="info"
                    showIcon
                    message="定期访问认证（Access Certification）：发起活动时自动快照当前租户全部生效角色权限，复核人可逐条选择「保留」或「回收」（回收即刻吊销权限并驱逐授权缓存）。"
                  />
                  <Space wrap>
                    <Input
                      placeholder="认证活动名称（如 2026 Q4 季度权限复核）"
                      value={newCampaignName}
                      onChange={(e) => setNewCampaignName(e.target.value)}
                      style={{ width: 320 }}
                    />
                    <Button
                      type="primary"
                      icon={<PlusOutlined />}
                      loading={certLoading}
                      onClick={() => void handleCreateCampaign()}
                    >
                      发起访问认证活动
                    </Button>
                    <Button icon={<ReloadOutlined />} onClick={() => void loadCampaigns()}>
                      刷新列表
                    </Button>
                  </Space>

                  <Table<AccessCertificationCampaign>
                    rowKey="id"
                    size="small"
                    loading={certLoading}
                    dataSource={campaigns}
                    pagination={{ pageSize: 5 }}
                    columns={[
                      { title: '活动名称', dataIndex: 'campaignName' },
                      {
                        title: '状态',
                        dataIndex: 'status',
                        width: 100,
                        render: (v: string) => <Tag color={v === 'OPEN' ? 'blue' : 'default'}>{v}</Tag>,
                      },
                      {
                        title: '创建时间',
                        dataIndex: 'createdAt',
                        render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
                      },
                      {
                        title: '操作',
                        key: 'act',
                        width: 180,
                        render: (_, c) => (
                          <Space size="small">
                            <Button
                              type="link"
                              size="small"
                              onClick={() => void loadCampaignItems(c.id)}
                            >
                              复核明细
                            </Button>
                            {c.status === 'OPEN' && (
                              <Popconfirm
                                title="关闭此访问认证活动？"
                                onConfirm={() => void handleCloseCampaign(c.id)}
                              >
                                <Button type="link" size="small">
                                  归档关闭
                                </Button>
                              </Popconfirm>
                            )}
                          </Space>
                        ),
                      },
                    ]}
                  />

                  {selectedCampaignId && (
                    <Card size="small" title={`复核明细（活动 ID: ${selectedCampaignId}）`}>
                      <Table<AccessCertificationItem>
                        rowKey="id"
                        size="small"
                        loading={certLoading}
                        dataSource={certItems}
                        pagination={{ pageSize: 10 }}
                        columns={[
                          { title: '角色 ID', dataIndex: 'roleId', width: 150 },
                          {
                            title: '权限项',
                            key: 'perm',
                            render: (_, item) => (
                              <Tag color="geekblue" className="font-mono">
                                {item.resourceCode}:{item.operationCode}
                              </Tag>
                            ),
                          },
                          {
                            title: '复核结论',
                            dataIndex: 'decision',
                            width: 110,
                            render: (v: string) => (
                              <Tag color={v === 'KEEP' ? 'green' : v === 'REVOKE' ? 'red' : 'gold'}>
                                {v}
                              </Tag>
                            ),
                          },
                          {
                            title: '操作',
                            key: 'decide',
                            width: 160,
                            render: (_, item) => (
                              <Space size="small">
                                <Button
                                  type="link"
                                  size="small"
                                  icon={<CheckCircleOutlined />}
                                  onClick={() => void handleDecideCertItem(item, 'KEEP')}
                                >
                                  保留
                                </Button>
                                <Popconfirm
                                  title="确认回收该角色权限？"
                                  okButtonProps={{ danger: true }}
                                  onConfirm={() => void handleDecideCertItem(item, 'REVOKE')}
                                >
                                  <Button type="link" size="small" danger icon={<StopOutlined />}>
                                    回收
                                  </Button>
                                </Popconfirm>
                              </Space>
                            ),
                          },
                        ]}
                      />
                    </Card>
                  )}
                </div>
              ),
            },
          ]}
        />
      </Card>

      <Card title="最近仿真与查询记录" className="rounded-2xl">
        <Table
          columns={recentColumns}
          dataSource={recent}
          rowKey="decisionId"
          pagination={{
            defaultPageSize: 10,
            pageSizeOptions: ['10', '20', '50', '100'],
            showSizeChanger: true,
            showTotal: (total) => `共 ${total} 条记录`,
          }}
          scroll={{ x: true }}
          locale={{
            emptyText: (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description="暂无记录，请在上方执行授权仿真或输入决策 ID 查询"
              />
            ),
          }}
        />
      </Card>
    </div>
  )
}
