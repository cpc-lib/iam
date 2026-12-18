import { useCallback, useEffect, useRef, useState } from 'react'
import {
  CheckCircleOutlined,
  DeleteOutlined,
  DeploymentUnitOutlined,
  EditOutlined,
  PartitionOutlined,
  PlayCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  StopOutlined,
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
  InputNumber,
  Modal,
  Popconfirm,
  Segmented,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import {
  createWorkflowModel,
  createWorkflowRoute,
  deleteWorkflowRoute,
  disableWorkflowModel,
  getWorkflowEngineInfo,
  listWorkflowModels,
  listWorkflowRoutes,
  previewWorkflowRoute,
  publishWorkflowModel,
  updateWorkflowModel,
  updateWorkflowRoute,
  validateWorkflowBpmn,
  type WorkflowEngineInfo,
} from '@/api/workflow'
import { resolveErrorMessage } from '@/api/client/errors'
import { BpmnDesigner, type BpmnDesignerHandle } from '@/components/workflow/BpmnDesigner'
import { DingTalkFlowDesigner } from '@/components/workflow/DingTalkFlowDesigner'
import { BPMN_TEMPLATE_PRESETS } from '@/components/workflow/bpmnTemplates'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { useAuthStore } from '@/stores/auth'
import { dayjs } from '@/utils/dayjs'
import type { RoutePreviewResult, WorkflowModelItem, WorkflowRouteItem } from '@/types/workflow'

const MODEL_STATUS_MAP: Record<string, { color: string; label: string }> = {
  DRAFT: { color: 'default', label: '草稿' },
  PUBLISHED: { color: 'success', label: '已发布' },
  DISABLED: { color: 'error', label: '已停用' },
}

const REQUEST_TYPE_OPTIONS = [
  { value: 'ROLE_ASSIGN', label: '租户角色授权 (ROLE_ASSIGN)' },
  { value: 'TEAM_ROLE_ASSIGN', label: '团队角色授权 (TEAM_ROLE_ASSIGN)' },
  { value: 'RESOURCE_SHARE', label: '资源实例共享 (RESOURCE_SHARE)' },
]

export default function WorkflowModelsPage() {
  const { message } = App.useApp()
  const user = useAuthStore((s) => s.user)
  const tenantId = user?.tenantId ?? ''
  const { hasOperation } = usePageSchema('workflow-models')

  const [models, setModels] = useState<WorkflowModelItem[]>([])
  const [routes, setRoutes] = useState<WorkflowRouteItem[]>([])
  const [engineInfo, setEngineInfo] = useState<WorkflowEngineInfo | null>(null)
  const [loading, setLoading] = useState(false)

  // 新建模型基础信息弹窗
  const [createModalOpen, setCreateModalOpen] = useState(false)
  const [createForm] = Form.useForm<{
    modelKey: string
    modelName: string
    description?: string
    templateKey: string
  }>()

  // 全屏 BPMN / 钉钉式流程设计器抽屉
  const [designerOpen, setDesignerOpen] = useState(false)
  const [designerMode, setDesignerMode] = useState<'dingtalk' | 'bpmn'>('dingtalk')
  const [designerXml, setDesignerXml] = useState('')
  const [activeModel, setActiveModel] = useState<WorkflowModelItem | null>(null)
  const [savingXml, setSavingXml] = useState(false)
  const [validating, setValidating] = useState(false)
  const designerRef = useRef<BpmnDesignerHandle | null>(null)

  const handleSwitchDesignerMode = async (nextMode: 'dingtalk' | 'bpmn') => {
    if (nextMode === designerMode) return
    if (designerRef.current) {
      try {
        const latestXml = await designerRef.current.exportXml()
        setDesignerXml(latestXml)
      } catch {
        // keep current designerXml
      }
    }
    setDesignerMode(nextMode)
  }

  // 路由规则弹窗
  const [creatingModel, setCreatingModel] = useState(false)
  const [routeModalOpen, setRouteModalOpen] = useState(false)
  const [savingRoute, setSavingRoute] = useState(false)
  const [editingRoute, setEditingRoute] = useState<WorkflowRouteItem | null>(null)
  const [routeForm] = Form.useForm<{
    routeName: string
    requestType: string
    priority: number
    modelKey: string
    minDurationHours?: number
    maxDurationHours?: number
    status?: string
  }>()

  // 链路试运行预览
  const [previewOpen, setPreviewOpen] = useState(false)
  const [runningPreview, setRunningPreview] = useState(false)
  const [previewResult, setPreviewResult] = useState<RoutePreviewResult | null>(null)
  const [previewForm] = Form.useForm<{ requestType: string; durationHours: number; targetId?: string }>()

  const loadData = useCallback(async () => {
    setLoading(true)
    try {
      const [mList, rList, info] = await Promise.all([
        listWorkflowModels(tenantId),
        listWorkflowRoutes(tenantId),
        getWorkflowEngineInfo().catch(() => null),
      ])
      setModels(mList)
      setRoutes(rList)
      setEngineInfo(info)
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setLoading(false)
    }
  }, [tenantId, message])

  useEffect(() => {
    void loadData()
  }, [loadData])

  const handleCreateModel = async () => {
    try {
      const values = await createForm.validateFields()
      setCreatingModel(true)
      const preset =
        BPMN_TEMPLATE_PRESETS.find((p) => p.key === values.templateKey) ?? BPMN_TEMPLATE_PRESETS[0]
      const bpmnXml = preset.buildXml(values.modelKey.trim(), values.modelName.trim())
      const created = await createWorkflowModel({
        tenantId,
        modelKey: values.modelKey.trim(),
        modelName: values.modelName.trim(),
        description: values.description,
        bpmnXml,
      })
      message.success(`流程模型「${created.modelName}」已创建，正在打开 BPMN 设计器`)
      setCreateModalOpen(false)
      createForm.resetFields()
      setModels((prev) => [created, ...prev])
      setActiveModel(created)
      setDesignerXml(created.bpmnXml)
      setDesignerMode('dingtalk')
      setDesignerOpen(true)
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setCreatingModel(false)
    }
  }

  const handleValidateDesignerXml = async () => {
    if (!designerRef.current) return
    setValidating(true)
    try {
      const xml = await designerRef.current.exportXml()
      const res = await validateWorkflowBpmn(xml)
      if (res.valid) {
        message.success('BPMN 2.0 安全与结构校验通过（无 XXE / 无脚本注入 / 表达式合规）')
      } else {
        Modal.error({
          title: 'BPMN 安全校验未通过',
          content: (
            <ul className="list-disc pl-4 text-xs space-y-1">
              {res.errors.map((e, i) => (
                <li key={i}>{e}</li>
              ))}
            </ul>
          ),
        })
      }
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setValidating(false)
    }
  }

  const handleSaveDesignerXml = async (publishAfterSave: boolean) => {
    if (!activeModel || !designerRef.current) return
    setSavingXml(true)
    try {
      const xml = await designerRef.current.exportXml()
      let updated = await updateWorkflowModel(activeModel.id, {
        tenantId,
        modelName: activeModel.modelName,
        description: activeModel.description,
        bpmnXml: xml,
      })
      if (publishAfterSave) {
        updated = await publishWorkflowModel(tenantId, updated.id)
        message.success(`流程「${updated.modelName}」已发布至 Flowable 引擎（v${updated.latestVersion}）`)
      } else {
        message.success('BPMN 流程图草稿已保存')
      }
      setActiveModel(updated)
      setModels((prev) => prev.map((m) => (m.id === updated.id ? updated : m)))
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setSavingXml(false)
    }
  }

  const handlePublishRow = async (record: WorkflowModelItem) => {
    try {
      const updated = await publishWorkflowModel(tenantId, record.id)
      message.success(`已部署至 Flowable 引擎（版本 v${updated.latestVersion}）`)
      setModels((prev) => prev.map((m) => (m.id === updated.id ? updated : m)))
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const handleDisableRow = async (record: WorkflowModelItem) => {
    try {
      const updated = await disableWorkflowModel(tenantId, record.id)
      message.success(`已停用流程「${updated.modelName}」`)
      setModels((prev) => prev.map((m) => (m.id === updated.id ? updated : m)))
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const handleSaveRoute = async () => {
    try {
      const values = await routeForm.validateFields()
      setSavingRoute(true)
      const cond: Record<string, number> = {}
      if (values.minDurationHours && values.minDurationHours > 0) {
        cond.minDurationHours = values.minDurationHours
      }
      if (values.maxDurationHours && values.maxDurationHours > 0) {
        cond.maxDurationHours = values.maxDurationHours
      }
      const matchConditionJson = Object.keys(cond).length > 0 ? JSON.stringify(cond) : null

      if (editingRoute) {
        const updated = await updateWorkflowRoute(editingRoute.id, {
          tenantId,
          routeName: values.routeName,
          requestType: values.requestType,
          priority: values.priority,
          matchConditionJson,
          modelKey: values.modelKey,
          status: values.status || 'ACTIVE',
        })
        setRoutes((prev) => prev.map((r) => (r.id === updated.id ? updated : r)))
        message.success('审批路由规则已更新')
      } else {
        const created = await createWorkflowRoute({
          tenantId,
          routeName: values.routeName,
          requestType: values.requestType,
          priority: values.priority,
          matchConditionJson,
          modelKey: values.modelKey,
        })
        setRoutes((prev) => [...prev, created])
        message.success('审批路由规则已创建并激活')
      }
      setRouteModalOpen(false)
      setEditingRoute(null)
      routeForm.resetFields()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setSavingRoute(false)
    }
  }

  const handleRunPreview = async () => {
    try {
      const values = await previewForm.validateFields()
      setRunningPreview(true)
      const res = await previewWorkflowRoute({
        tenantId,
        requestType: values.requestType,
        durationHours: values.durationHours,
        targetId: values.targetId || undefined,
      })
      setPreviewResult(res)
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setRunningPreview(false)
    }
  }

  const modelColumns: ColumnsType<WorkflowModelItem> = [
    {
      title: '流程编码',
      dataIndex: 'modelKey',
      width: 180,
      render: (k: string) => <Typography.Text code>{k}</Typography.Text>,
    },
    {
      title: '流程名称',
      dataIndex: 'modelName',
      width: 200,
      render: (name: string, r) => (
        <div>
          <div className="font-medium text-slate-800">{name}</div>
          {r.description && <div className="text-xs text-slate-400 truncate max-w-[240px]">{r.description}</div>}
        </div>
      ),
    },
    {
      title: '发布状态',
      dataIndex: 'status',
      width: 110,
      render: (s: string) => {
        const m = MODEL_STATUS_MAP[s] ?? { color: 'default', label: s }
        return <Tag color={m.color}>{m.label}</Tag>
      },
    },
    {
      title: 'Flowable 版本',
      dataIndex: 'latestVersion',
      width: 120,
      render: (v: number) => (v > 0 ? <Tag color="blue">v{v}</Tag> : <span className="text-slate-400">未部署</span>),
    },
    {
      title: '更新时间',
      dataIndex: 'updatedAt',
      width: 170,
      render: (t: string) => dayjs(t).format('YYYY-MM-DD HH:mm:ss'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 260,
      render: (_, record) => (
        <Space size="small">
          {hasOperation('workflow-model:update') && (
            <Button
              size="small"
              icon={<EditOutlined />}
              onClick={() => {
                setActiveModel(record)
                setDesignerXml(record.bpmnXml)
                setDesignerMode('dingtalk')
                setDesignerOpen(true)
              }}
            >
              设计流程图
            </Button>
          )}
          {hasOperation('workflow-model:publish') && (
            <Button
              size="small"
              type="primary"
              ghost
              icon={<DeploymentUnitOutlined />}
              onClick={() => void handlePublishRow(record)}
            >
              发布部署
            </Button>
          )}
          {record.status === 'PUBLISHED' && hasOperation('workflow-model:publish') && (
            <Button
              size="small"
              danger
              icon={<StopOutlined />}
              onClick={() => void handleDisableRow(record)}
            >
              停用
            </Button>
          )}
        </Space>
      ),
    },
  ]

  const routeColumns: ColumnsType<WorkflowRouteItem> = [
    { title: '路由名称', dataIndex: 'routeName', width: 200 },
    {
      title: '申请类型',
      dataIndex: 'requestType',
      width: 180,
      render: (t: string) => <Tag color="blue">{t}</Tag>,
    },
    { title: '优先级', dataIndex: 'priority', width: 90 },
    {
      title: '匹配条件 (JSON)',
      dataIndex: 'matchConditionJson',
      render: (c?: string | null) => (c ? <Typography.Text code>{c}</Typography.Text> : <Tag>默认兜底匹配</Tag>),
    },
    {
      title: '目标流程编码',
      dataIndex: 'modelKey',
      width: 180,
      render: (k: string) => <Typography.Text code>{k}</Typography.Text>,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (s: string) => <Tag color={s === 'ACTIVE' ? 'success' : 'default'}>{s === 'ACTIVE' ? '启用' : '停用'}</Tag>,
    },
    {
      title: '操作',
      key: 'actions',
      width: 160,
      render: (_, r) =>
        hasOperation('workflow-model:update-route') ? (
          <Space size="small">
            <Button
              size="small"
              icon={<EditOutlined />}
              onClick={() => {
                setEditingRoute(r)
                let parsed: { minDurationHours?: number; maxDurationHours?: number } = {}
                try {
                  if (r.matchConditionJson) parsed = JSON.parse(r.matchConditionJson)
                } catch {
                  // ignore
                }
                routeForm.setFieldsValue({
                  routeName: r.routeName,
                  requestType: r.requestType,
                  priority: r.priority,
                  modelKey: r.modelKey,
                  status: r.status,
                  minDurationHours: parsed.minDurationHours,
                  maxDurationHours: parsed.maxDurationHours,
                })
                setRouteModalOpen(true)
              }}
            >
              编辑
            </Button>
            <Popconfirm
              title="确认删除该审批路由绑定？"
              description="删除后若该申请类型无其余激活路由，按 Fail-Closed 策略将禁止提交申请。"
              onConfirm={async () => {
                try {
                  await deleteWorkflowRoute(tenantId, r.id)
                  setRoutes((prev) => prev.filter((item) => item.id !== r.id))
                  message.success('路由已删除')
                } catch (err) {
                  message.error(resolveErrorMessage(err))
                }
              }}
            >
              <Button size="small" danger icon={<DeleteOutlined />} />
            </Popconfirm>
          </Space>
        ) : (
          <Typography.Text type="secondary">只读</Typography.Text>
        ),
    },
  ]

  const publishedModels = models.filter((m) => m.status === 'PUBLISHED')

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <Space align="center">
            <Typography.Title level={4} className="!mb-0">
              审批流程配置（BPMN 2.0 双引擎）
            </Typography.Title>
            {engineInfo && (
              <Tag color={engineInfo.engineType === 'NATIVE' ? 'purple' : 'blue'}>
                当前引擎：{engineInfo.displayName}
              </Tag>
            )}
          </Space>
          <div className="mt-1">
            <Typography.Text type="secondary">
              可视化编排多级串行、会签/或签、条件路由、部门负责人逐级审批与抄送流程，支持 Flowable 7 与自研引擎一键切换（IAM_WORKFLOW_ENGINE）。
            </Typography.Text>
          </div>
        </div>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => void loadData()} loading={loading}>
            刷新
          </Button>
          <Button
            icon={<PlayCircleOutlined />}
            onClick={() => {
              setPreviewResult(null)
              previewForm.setFieldsValue({ requestType: 'ROLE_ASSIGN', durationHours: 168 })
              setPreviewOpen(true)
            }}
          >
            试运行路由预览
          </Button>
          {hasOperation('workflow-model:create') && (
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={() => {
                createForm.setFieldsValue({ templateKey: BPMN_TEMPLATE_PRESETS[0].key })
                setCreateModalOpen(true)
              }}
            >
              新建 BPMN 流程
            </Button>
          )}
        </Space>
      </div>

      <Alert
        type="info"
        showIcon
        icon={<SafetyCertificateOutlined />}
        message="严格 Fail-Closed 生效机制：每类权限申请（角色授权 / 团队角色 / 资源共享）必须先发布 BPMN 流程并在「审批路由绑定」中激活映射，否则系统自动拒绝提交申请。"
      />

      <Card className="rounded-2xl shadow-sm">
        <Tabs
          items={[
            {
              key: 'models',
              label: (
                <Space>
                  <PartitionOutlined />
                  BPMN 流程模型 ({models.length})
                </Space>
              ),
              children: (
                <Table<WorkflowModelItem>
                  rowKey="id"
                  loading={loading}
                  columns={modelColumns}
                  dataSource={models}
                  pagination={{ pageSize: 10 }}
                  locale={{
                    emptyText: <Empty description="暂无审批流程模型，点击右上角「新建 BPMN 流程」快速创建" />,
                  }}
                />
              ),
            },
            {
              key: 'routes',
              label: (
                <Space>
                  <DeploymentUnitOutlined />
                  审批路由绑定 ({routes.length})
                </Space>
              ),
              children: (
                <div className="space-y-3">
                  {hasOperation('workflow-model:update-route') && (
                    <div className="flex justify-end">
                      <Button
                        type="primary"
                        icon={<PlusOutlined />}
                        onClick={() => {
                          setEditingRoute(null)
                          routeForm.resetFields()
                          routeForm.setFieldsValue({ priority: 100, status: 'ACTIVE', requestType: 'ROLE_ASSIGN' })
                          setRouteModalOpen(true)
                        }}
                      >
                        新增审批路由绑定
                      </Button>
                    </div>
                  )}
                  <Table<WorkflowRouteItem>
                    rowKey="id"
                    loading={loading}
                    columns={routeColumns}
                    dataSource={routes}
                    pagination={{ pageSize: 10 }}
                    locale={{
                      emptyText: <Empty description="尚未绑定任何路由，当前所有权限申请提交将被 Fail-Closed 拦截" />,
                    }}
                  />
                </div>
              ),
            },
          ]}
        />
      </Card>

      {/* 新建模型基础信息弹窗 */}
      <Modal
        title="新建 BPMN 2.0 审批流程模型"
        open={createModalOpen}
        confirmLoading={creatingModel}
        onCancel={() => setCreateModalOpen(false)}
        onOk={() => void handleCreateModel()}
        okText="创建并打开设计器"
      >
        <Form form={createForm} layout="vertical" className="pt-2">
          <Form.Item
            name="modelKey"
            label="流程编码（Process ID，租户内唯一）"
            rules={[
              { required: true, message: '请输入流程编码' },
              { pattern: /^[a-zA-Z][a-zA-Z0-9_-]{2,63}$/, message: '字母开头，3-64位字母/数字/下划线/短横线' },
            ]}
          >
            <Input placeholder="例如：role_assign_multi_stage" />
          </Form.Item>
          <Form.Item
            name="modelName"
            label="流程名称"
            rules={[{ required: true, message: '请输入流程名称' }]}
          >
            <Input placeholder="例如：高危角色多级会签审批流" />
          </Form.Item>
          <Form.Item name="templateKey" label="初始审批模式模板">
            <Select
              options={BPMN_TEMPLATE_PRESETS.map((p) => ({
                value: p.key,
                label: p.name,
              }))}
            />
          </Form.Item>
          <Form.Item name="description" label="说明">
            <Input.TextArea rows={2} placeholder="描述适用场景与安全策略" />
          </Form.Item>
        </Form>
      </Modal>

      {/* 全屏 bpmn-js 流程设计器抽屉 */}
      <Drawer
        title={
          activeModel ? (
            <Space>
              <span>BPMN 流程设计器：{activeModel.modelName}</span>
              <Tag color="blue">{activeModel.modelKey}</Tag>
              {activeModel.latestVersion > 0 && <Tag color="green">已发布 v{activeModel.latestVersion}</Tag>}
            </Space>
          ) : (
            'BPMN 流程设计器'
          )
        }
        open={designerOpen}
        onClose={() => setDesignerOpen(false)}
        width="95vw"
        destroyOnClose
        extra={
          <Space>
            <Segmented<'dingtalk' | 'bpmn'>
              value={designerMode}
              onChange={(val) => void handleSwitchDesignerMode(val)}
              options={[
                { label: '钉钉式审批设计', value: 'dingtalk' },
                { label: 'BPMN 2.0 画布', value: 'bpmn' },
              ]}
            />
            {hasOperation('workflow-model:validate') && (
              <Button
                icon={<SafetyCertificateOutlined />}
                loading={validating}
                onClick={() => void handleValidateDesignerXml()}
              >
                安全体检
              </Button>
            )}
            {hasOperation('workflow-model:update') && (
              <Button loading={savingXml} onClick={() => void handleSaveDesignerXml(false)}>
                保存草稿
              </Button>
            )}
            {hasOperation('workflow-model:publish') && (
              <Button
                type="primary"
                icon={<CheckCircleOutlined />}
                loading={savingXml}
                onClick={() => void handleSaveDesignerXml(true)}
              >
                保存并发布部署
              </Button>
            )}
          </Space>
        }
      >
        {activeModel &&
          (designerMode === 'dingtalk' ? (
            <DingTalkFlowDesigner
              ref={designerRef}
              initialXml={designerXml || activeModel.bpmnXml}
              processKey={activeModel.modelKey}
              processName={activeModel.modelName}
              tenantId={tenantId}
              onXmlChange={setDesignerXml}
            />
          ) : (
            <BpmnDesigner
              ref={designerRef}
              initialXml={designerXml || activeModel.bpmnXml}
              processKey={activeModel.modelKey}
              processName={activeModel.modelName}
              onXmlChange={setDesignerXml}
            />
          ))}
      </Drawer>

      {/* 路由绑定弹窗 */}
      <Modal
        title={editingRoute ? '编辑审批路由绑定' : '新增审批路由绑定'}
        open={routeModalOpen}
        confirmLoading={savingRoute}
        onCancel={() => {
          setRouteModalOpen(false)
          setEditingRoute(null)
        }}
        onOk={() => void handleSaveRoute()}
      >
        <Form form={routeForm} layout="vertical" className="pt-2">
          <Form.Item name="routeName" label="路由名称" rules={[{ required: true, message: '请输入路由名称' }]}>
            <Input placeholder="例如：角色申请默认审批路由" />
          </Form.Item>
          <Form.Item name="requestType" label="申请类型" rules={[{ required: true }]}>
            <Select options={REQUEST_TYPE_OPTIONS} />
          </Form.Item>
          <Form.Item
            name="modelKey"
            label="绑定已发布流程模型"
            rules={[{ required: true, message: '请选择已发布的流程模型' }]}
          >
            <Select
              placeholder={publishedModels.length === 0 ? '请先发布至少一个 BPMN 模型' : '选择已发布流程'}
              options={publishedModels.map((m) => ({
                value: m.modelKey,
                label: `${m.modelName} (${m.modelKey} v${m.latestVersion})`,
              }))}
            />
          </Form.Item>
          <Form.Item name="priority" label="匹配优先级（越小越优先）" rules={[{ required: true }]}>
            <InputNumber min={1} max={9999} className="w-full" />
          </Form.Item>
          <div className="grid grid-cols-2 gap-3">
            <Form.Item name="minDurationHours" label="最小申请时长(h，可选)">
              <InputNumber min={1} className="w-full" placeholder="如 169" />
            </Form.Item>
            <Form.Item name="maxDurationHours" label="最大申请时长(h，可选)">
              <InputNumber min={1} className="w-full" placeholder="如 720" />
            </Form.Item>
          </div>
          {editingRoute && (
            <Form.Item name="status" label="状态">
              <Select
                options={[
                  { value: 'ACTIVE', label: '启用 (ACTIVE)' },
                  { value: 'DISABLED', label: '停用 (DISABLED)' },
                ]}
              />
            </Form.Item>
          )}
        </Form>
      </Modal>

      {/* 路由试运行预览弹窗 */}
      <Modal
        title="审批路由试运行预览（Fail-Closed 验证）"
        open={previewOpen}
        confirmLoading={runningPreview}
        onCancel={() => setPreviewOpen(false)}
        onOk={() => void handleRunPreview()}
        okText="执行模拟匹配"
      >
        <Form form={previewForm} layout="vertical" className="pt-2">
          <Form.Item name="requestType" label="申请类型" rules={[{ required: true }]}>
            <Select options={REQUEST_TYPE_OPTIONS} />
          </Form.Item>
          <Form.Item name="durationHours" label="申请时长 (小时)" rules={[{ required: true }]}>
            <InputNumber min={1} max={8760} className="w-full" />
          </Form.Item>
          <Form.Item name="targetId" label="目标角色/团队/资源 ID（可选）">
            <Input placeholder="留空表示匹配通用规则" />
          </Form.Item>
        </Form>
        {previewResult && (
          <div className="mt-3">
            {previewResult.matched ? (
              <Alert
                type="success"
                showIcon
                message={`命中路由「${previewResult.routeName}」→ 流程 ${previewResult.modelKey}`}
                description={
                  <div className="mt-2 space-y-1 text-xs">
                    {previewResult.nodes.map((n, idx) => (
                      <div key={n.activityId}>
                        {idx + 1}. <b>{n.activityName}</b>（{n.nodeType === 'CC' ? '抄送' : `${n.approvalMode} / ${n.assigneeStrategy}`}）
                      </div>
                    ))}
                  </div>
                }
              />
            ) : (
              <Alert
                type="error"
                showIcon
                message="未命中激活路由 — 严格 Fail-Closed 拦截"
                description={previewResult.blockReason}
              />
            )}
          </div>
        )}
      </Modal>
    </div>
  )
}
