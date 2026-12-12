import { forwardRef, useCallback, useEffect, useImperativeHandle, useRef, useState } from 'react'
import BpmnModeler from 'bpmn-js/lib/Modeler'
import 'bpmn-js/dist/assets/diagram-js.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-embedded.css'
import {
  Alert,
  Button,
  Divider,
  Form,
  Input,
  InputNumber,
  Select,
  Space,
  Switch,
  Tag,
  Typography,
} from 'antd'
import {
  CompressOutlined,
  RedoOutlined,
  UndoOutlined,
  ZoomInOutlined,
  ZoomOutOutlined,
} from '@ant-design/icons'
import { BPMN_TEMPLATE_PRESETS } from './bpmnTemplates'
import type { ApprovalMode, AssigneeStrategy, EmptyAssigneePolicy } from '@/types/workflow'

export interface BpmnDesignerHandle {
  exportXml: () => Promise<string>
  importXml: (xml: string) => Promise<void>
}

interface BpmnDesignerProps {
  initialXml: string
  processKey: string
  processName: string
  onXmlChange?: (xml: string) => void
}

interface BpmnBusinessObject {
  id: string
  name?: string
  $type: string
  $attrs?: Record<string, string | undefined>
  conditionExpression?: { body?: string }
  loopCharacteristics?: unknown
}

interface BpmnElement {
  id: string
  type: string
  businessObject: BpmnBusinessObject
}

interface ModelingService {
  updateProperties: (element: BpmnElement, properties: Record<string, unknown>) => void
}

interface ModdleFactory {
  create: (type: string, attrs?: Record<string, unknown>) => unknown
}

interface CommandStack {
  undo: () => void
  redo: () => void
}

interface CanvasService {
  zoom: (val?: string | number) => number
}

interface EventBus {
  on: (event: string, cb: (evt: { newSelection?: BpmnElement[] }) => void) => void
}

interface NodePanelValues {
  name: string
  nodeType: string
  approvalMode: ApprovalMode
  quorumThreshold: number
  assigneeStrategy: AssigneeStrategy
  userIdsText: string
  roleIdsText: string
  positionIdsText: string
  deptLevel: number
  escalateIfMissing: boolean
  emptyAssigneePolicy: EmptyAssigneePolicy
  fallbackUserIdsText: string
  allowReturn: boolean
  allowTransfer: boolean
  allowAddSign: boolean
  ccUserIdsText: string
  conditionField: string
  conditionOp: string
  conditionValue: string
  conditionRaw: string
}

function parseJsonSafe(raw?: string): Record<string, unknown> {
  if (!raw) return {}
  try {
    return JSON.parse(raw) as Record<string, unknown>
  } catch {
    return {}
  }
}

function toIdArray(text?: string): string[] {
  if (!text) return []
  return text
    .split(/[,，\s]+/)
    .map((s) => s.trim())
    .filter((s) => /^\d+$/.test(s))
}

function readIamAttr(bo: BpmnBusinessObject, key: string): string | undefined {
  return bo.$attrs?.[`iam:${key}`] ?? bo.$attrs?.[key]
}

export const BpmnDesigner = forwardRef<BpmnDesignerHandle, BpmnDesignerProps>(
  function BpmnDesigner({ initialXml, processKey, processName, onXmlChange }, ref) {
    const containerRef = useRef<HTMLDivElement | null>(null)
    const modelerRef = useRef<BpmnModeler | null>(null)
    const [selectedEl, setSelectedEl] = useState<BpmnElement | null>(null)
    const [panelForm] = Form.useForm<NodePanelValues>()

    const syncPanelFromElement = useCallback(
      (el: BpmnElement | null) => {
        if (!el) {
          panelForm.resetFields()
          return
        }
        const bo = el.businessObject
        const assigneeCfg = parseJsonSafe(readIamAttr(bo, 'assigneeConfig'))
        const fallbackCfg = parseJsonSafe(readIamAttr(bo, 'fallbackConfig'))
        const ccCfg = parseJsonSafe(readIamAttr(bo, 'ccConfig'))

        const userIds = Array.isArray(assigneeCfg.userIds) ? assigneeCfg.userIds.join(', ') : ''
        const roleIds = Array.isArray(assigneeCfg.roleIds) ? assigneeCfg.roleIds.join(', ') : ''
        const posIds = Array.isArray(assigneeCfg.positionIds) ? assigneeCfg.positionIds.join(', ') : ''
        const fbUsers = Array.isArray(fallbackCfg.userIds) ? fallbackCfg.userIds.join(', ') : ''
        const ccUsers = Array.isArray(ccCfg.userIds) ? ccCfg.userIds.join(', ') : ''

        panelForm.setFieldsValue({
          name: bo.name ?? '',
          nodeType: readIamAttr(bo, 'nodeType') ?? (el.type === 'bpmn:ServiceTask' ? 'CC' : 'APPROVAL'),
          approvalMode: (readIamAttr(bo, 'approvalMode') as ApprovalMode) ?? 'OR_SIGN',
          quorumThreshold: Number(readIamAttr(bo, 'quorumThreshold') ?? '1') || 1,
          assigneeStrategy: (readIamAttr(bo, 'assigneeStrategy') as AssigneeStrategy) ?? 'DEPT_LEADER',
          userIdsText: userIds,
          roleIdsText: roleIds,
          positionIdsText: posIds,
          deptLevel: Number(assigneeCfg.deptLevel ?? 1) || 1,
          escalateIfMissing: Boolean(assigneeCfg.escalateIfMissing ?? false),
          emptyAssigneePolicy: (readIamAttr(bo, 'emptyAssigneePolicy') as EmptyAssigneePolicy) ?? 'BLOCK',
          fallbackUserIdsText: fbUsers,
          allowReturn: readIamAttr(bo, 'allowReturn') !== 'false',
          allowTransfer: readIamAttr(bo, 'allowTransfer') !== 'false',
          allowAddSign: readIamAttr(bo, 'allowAddSign') !== 'false',
          ccUserIdsText: ccUsers,
          conditionField: 'durationHours',
          conditionOp: '>',
          conditionValue: '168',
          conditionRaw: bo.conditionExpression?.body ?? '',
        })
      },
      [panelForm],
    )

    useEffect(() => {
      const container = containerRef.current
      if (!container) return

      const modeler = new BpmnModeler({ container })
      modelerRef.current = modeler

      const eventBus = modeler.get('eventBus') as EventBus
      eventBus.on('selection.changed', (evt) => {
        const next = evt.newSelection && evt.newSelection.length === 1 ? evt.newSelection[0] : null
        setSelectedEl(next)
        syncPanelFromElement(next)
      })

      let cancelled = false
      if (initialXml) {
        void modeler
          .importXML(initialXml)
          .then(() => {
            if (cancelled) return
            const canvas = modeler.get('canvas') as CanvasService
            canvas.zoom('fit-viewport')
          })
          .catch(() => {
            // 组件已卸载或初始 XML 解析异常时避免未捕获拒绝
          })
      }

      return () => {
        cancelled = true
        modeler.destroy()
        modelerRef.current = null
      }
      // Only initialize once per drawer open; external XML switches use imperative importXml
      // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [])

    useImperativeHandle(
      ref,
      () => ({
        exportXml: async () => {
          const modeler = modelerRef.current
          if (!modeler) return initialXml
          const { xml } = await modeler.saveXML({ format: true })
          return xml ?? initialXml
        },
        importXml: async (xml: string) => {
          const modeler = modelerRef.current
          if (!modeler) return
          await modeler.importXML(xml)
          const canvas = modeler.get('canvas') as CanvasService
          canvas.zoom('fit-viewport')
          setSelectedEl(null)
        },
      }),
      [initialXml],
    )

    const notifyXmlChanged = useCallback(async () => {
      const modeler = modelerRef.current
      if (!modeler || !onXmlChange) return
      const { xml } = await modeler.saveXML({ format: true })
      if (xml) onXmlChange(xml)
    }, [onXmlChange])

    const applyElementProperties = useCallback(
      (values: NodePanelValues) => {
        const modeler = modelerRef.current
        if (!modeler || !selectedEl) return
        const modeling = modeler.get('modeling') as ModelingService
        const moddle = modeler.get('moddle') as ModdleFactory

        if (selectedEl.type === 'bpmn:UserTask') {
          let assigneeConfig: Record<string, unknown> = {}
          if (values.assigneeStrategy === 'SPECIFIC_USERS') {
            assigneeConfig = { userIds: toIdArray(values.userIdsText) }
          } else if (values.assigneeStrategy === 'ROLE_MEMBERS') {
            assigneeConfig = { roleIds: toIdArray(values.roleIdsText) }
          } else if (values.assigneeStrategy === 'POSITION_HOLDERS') {
            assigneeConfig = { positionIds: toIdArray(values.positionIdsText) }
          } else if (values.assigneeStrategy === 'DEPT_LEADER') {
            assigneeConfig = {
              deptLevel: values.deptLevel || 1,
              escalateIfMissing: Boolean(values.escalateIfMissing),
            }
          }

          const fallbackConfig =
            values.emptyAssigneePolicy === 'FALLBACK_APPROVER'
              ? JSON.stringify({ userIds: toIdArray(values.fallbackUserIdsText) })
              : ''
          const ccUsers = toIdArray(values.ccUserIdsText)
          const ccConfig = ccUsers.length > 0 ? JSON.stringify({ userIds: ccUsers }) : ''

          const loopCharacteristics = moddle.create('bpmn:MultiInstanceLoopCharacteristics', {
            isSequential: false,
            'flowable:collection': '${iamAssigneeResolver.resolve(execution)}',
            'flowable:elementVariable': 'nodeAssignee',
            completionCondition: moddle.create('bpmn:FormalExpression', {
              body: '${iamCountersign.isCompleted(execution)}',
            }),
          })

          modeling.updateProperties(selectedEl, {
            name: values.name,
            'flowable:assignee': '${nodeAssignee}',
            'iam:nodeType': values.nodeType || 'APPROVAL',
            'iam:approvalMode': values.approvalMode,
            'iam:quorumThreshold': String(values.quorumThreshold || 1),
            'iam:assigneeStrategy': values.assigneeStrategy,
            'iam:assigneeConfig': JSON.stringify(assigneeConfig),
            'iam:emptyAssigneePolicy': values.emptyAssigneePolicy,
            'iam:fallbackConfig': fallbackConfig,
            'iam:allowReturn': String(Boolean(values.allowReturn)),
            'iam:allowTransfer': String(Boolean(values.allowTransfer)),
            'iam:allowAddSign': String(Boolean(values.allowAddSign)),
            'iam:ccConfig': ccConfig,
            loopCharacteristics,
          })
        } else if (selectedEl.type === 'bpmn:ServiceTask') {
          const ccUsers = toIdArray(values.ccUserIdsText)
          modeling.updateProperties(selectedEl, {
            name: values.name,
            'flowable:delegateExpression': '${iamCcDelegate}',
            'iam:nodeType': 'CC',
            'iam:ccConfig': JSON.stringify({ userIds: ccUsers }),
          })
        } else if (selectedEl.type === 'bpmn:SequenceFlow') {
          const exprBody = (values.conditionRaw || '').trim()
          const conditionExpression = exprBody
            ? moddle.create('bpmn:FormalExpression', { body: exprBody })
            : undefined
          modeling.updateProperties(selectedEl, {
            name: values.name,
            conditionExpression,
          })
        } else {
          modeling.updateProperties(selectedEl, { name: values.name })
        }

        void notifyXmlChanged()
      },
      [selectedEl, notifyXmlChanged],
    )

    const handleBuildCondition = () => {
      const f = panelForm.getFieldValue('conditionField') as string
      const op = panelForm.getFieldValue('conditionOp') as string
      const rawVal = String(panelForm.getFieldValue('conditionValue') ?? '').trim()
      if (!f || !op || !rawVal) return
      const formattedVal = f === 'durationHours' || f === 'targetId' ? rawVal : `'${rawVal}'`
      const expr = `\${${f} ${op} ${formattedVal}}`
      panelForm.setFieldValue('conditionRaw', expr)
      applyElementProperties(panelForm.getFieldsValue())
    }

    const handleApplyTemplate = async (presetKey: string) => {
      const preset = BPMN_TEMPLATE_PRESETS.find((p) => p.key === presetKey)
      if (!preset || !modelerRef.current) return
      const xml = preset.buildXml(processKey || 'iam_approval_flow', processName || '权限审批流')
      await modelerRef.current.importXML(xml)
      const canvas = modelerRef.current.get('canvas') as CanvasService
      canvas.zoom('fit-viewport')
      setSelectedEl(null)
      onXmlChange?.(xml)
    }

    const handleZoom = (delta: number | 'fit') => {
      const modeler = modelerRef.current
      if (!modeler) return
      const canvas = modeler.get('canvas') as CanvasService
      if (delta === 'fit') {
        canvas.zoom('fit-viewport')
      } else {
        const current = canvas.zoom()
        canvas.zoom(Math.max(0.3, Math.min(2.5, current + delta)))
      }
    }

    const handleUndoRedo = (dir: 'undo' | 'redo') => {
      const modeler = modelerRef.current
      if (!modeler) return
      const stack = modeler.get('commandStack') as CommandStack
      if (dir === 'undo') stack.undo()
      else stack.redo()
      void notifyXmlChanged()
    }

    const watchedStrategy = Form.useWatch('assigneeStrategy', panelForm)
    const watchedMode = Form.useWatch('approvalMode', panelForm)
    const watchedEmptyPolicy = Form.useWatch('emptyAssigneePolicy', panelForm)

    return (
      <div className="flex h-[calc(100vh-180px)] min-h-[560px] flex-col rounded-xl border border-slate-200 bg-white overflow-hidden">
        {/* 顶部工具栏 */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 bg-slate-50 px-3 py-2">
          <Space size="small" wrap>
            <Button size="small" icon={<UndoOutlined />} onClick={() => handleUndoRedo('undo')}>
              撤销
            </Button>
            <Button size="small" icon={<RedoOutlined />} onClick={() => handleUndoRedo('redo')}>
              重做
            </Button>
            <Divider type="vertical" />
            <Button size="small" icon={<ZoomInOutlined />} onClick={() => handleZoom(0.15)} />
            <Button size="small" icon={<ZoomOutOutlined />} onClick={() => handleZoom(-0.15)} />
            <Button size="small" icon={<CompressOutlined />} onClick={() => handleZoom('fit')}>
              适应画布
            </Button>
          </Space>
          <Space size="small">
            <Typography.Text type="secondary" className="text-xs">
              快速套用审批模板：
            </Typography.Text>
            <Select
              size="small"
              placeholder="选择内置审批模式模板..."
              style={{ width: 280 }}
              onChange={(v: string) => void handleApplyTemplate(v)}
              options={BPMN_TEMPLATE_PRESETS.map((p) => ({ value: p.key, label: p.name }))}
            />
          </Space>
        </div>

        {/* 主体：左画布 + 右侧中文属性面板 */}
        <div className="flex flex-1 min-h-0">
          <div ref={containerRef} className="flex-1 bg-slate-50/40" />

          <div className="w-[360px] shrink-0 overflow-y-auto border-l border-slate-200 bg-white p-4">
            {!selectedEl ? (
              <div className="space-y-3 pt-4">
                <Typography.Title level={5} className="!mb-1">
                  IAM 中文业务属性面板
                </Typography.Title>
                <Alert
                  type="info"
                  showIcon
                  message="点击左侧画布中的审批节点（UserTask）、抄送节点（ServiceTask）或条件连线（SequenceFlow）即可可视化配置审批规则。"
                />
                <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-600 space-y-1.5">
                  <div>• 支持审批模式：或签、全票会签（AND）、票数会签（M-of-N）、比例会签</div>
                  <div>• 支持动态选人：指定用户、角色成员、直属/逐级部门负责人（L1~L5）、岗位成员、团队管理员</div>
                  <div>• 安全红线：全链路防自审、空审批人默认阻断（Fail-Closed）、条件表达式受白名单保护</div>
                </div>
              </div>
            ) : (
              <Form
                form={panelForm}
                layout="vertical"
                size="small"
                onValuesChange={(_, allValues) => applyElementProperties(allValues)}
              >
                <div className="mb-3 flex items-center justify-between">
                  <Typography.Text strong>节点属性配置</Typography.Text>
                  <Tag color="blue">{selectedEl.type.replace('bpmn:', '')}</Tag>
                </div>

                <Form.Item name="name" label="节点/连线名称">
                  <Input placeholder="例如：直属主管审批" />
                </Form.Item>

                {selectedEl.type === 'bpmn:UserTask' && (
                  <>
                    <Form.Item name="nodeType" label="节点类型">
                      <Select
                        options={[
                          { value: 'APPROVAL', label: '标准审批节点' },
                          { value: 'APPLICANT_REVISE', label: '发起人修改重提节点' },
                        ]}
                      />
                    </Form.Item>

                    <Form.Item name="approvalMode" label="审批模式">
                      <Select
                        options={[
                          { value: 'OR_SIGN', label: '或签（任一人同意即通过）' },
                          { value: 'AND_SIGN', label: '会签 - 全票同意（AND）' },
                          { value: 'QUORUM_COUNT', label: '会签 - 票数阈值（M-of-N）' },
                          { value: 'QUORUM_PERCENT', label: '会签 - 比例阈值（%）' },
                        ]}
                      />
                    </Form.Item>

                    {(watchedMode === 'QUORUM_COUNT' || watchedMode === 'QUORUM_PERCENT') && (
                      <Form.Item
                        name="quorumThreshold"
                        label={watchedMode === 'QUORUM_COUNT' ? '最少同意人数 (M)' : '最少同意比例 (%)'}
                      >
                        <InputNumber min={1} max={watchedMode === 'QUORUM_PERCENT' ? 100 : 50} className="w-full" />
                      </Form.Item>
                    )}

                    <Divider className="!my-2" />

                    <Form.Item name="assigneeStrategy" label="审批人解析策略">
                      <Select
                        options={[
                          { value: 'DEPT_LEADER', label: '部门负责人（支持逐级向上 L1~L5）' },
                          { value: 'SPECIFIC_USERS', label: '指定用户 ID' },
                          { value: 'ROLE_MEMBERS', label: '指定角色成员' },
                          { value: 'POSITION_HOLDERS', label: '指定岗位成员' },
                          { value: 'TEAM_ADMIN', label: '目标团队成员/管理员' },
                        ]}
                      />
                    </Form.Item>

                    {watchedStrategy === 'DEPT_LEADER' && (
                      <>
                        <Form.Item name="deptLevel" label="部门汇报层级（1=直属部门负责人，2=上级部门）">
                          <InputNumber min={1} max={10} className="w-full" />
                        </Form.Item>
                        <Form.Item
                          name="escalateIfMissing"
                          label="本级未设负责人时自动向上查找"
                          valuePropName="checked"
                        >
                          <Switch />
                        </Form.Item>
                      </>
                    )}

                    {watchedStrategy === 'SPECIFIC_USERS' && (
                      <Form.Item name="userIdsText" label="指定审批人用户 ID（逗号分隔）">
                        <Input placeholder="例如：2001, 2002" />
                      </Form.Item>
                    )}

                    {watchedStrategy === 'ROLE_MEMBERS' && (
                      <Form.Item name="roleIdsText" label="审批角色 ID（逗号分隔）">
                        <Input placeholder="例如：3001" />
                      </Form.Item>
                    )}

                    {watchedStrategy === 'POSITION_HOLDERS' && (
                      <Form.Item name="positionIdsText" label="审批岗位 ID（逗号分隔）">
                        <Input placeholder="例如：4001" />
                      </Form.Item>
                    )}

                    <Divider className="!my-2" />

                    <Form.Item name="emptyAssigneePolicy" label="空审批人安全策略（Fail-Closed）">
                      <Select
                        options={[
                          { value: 'BLOCK', label: '严格阻断（推荐，无审批人禁止流转）' },
                          { value: 'FALLBACK_APPROVER', label: '降级转交兜底安全审批人' },
                        ]}
                      />
                    </Form.Item>

                    {watchedEmptyPolicy === 'FALLBACK_APPROVER' && (
                      <Form.Item name="fallbackUserIdsText" label="兜底安全审批人 ID（逗号分隔）">
                        <Input placeholder="例如：9001" />
                      </Form.Item>
                    )}

                    <div className="grid grid-cols-3 gap-2 py-1">
                      <Form.Item name="allowReturn" label="允许退回" valuePropName="checked" className="!mb-1">
                        <Switch />
                      </Form.Item>
                      <Form.Item name="allowTransfer" label="允许转办" valuePropName="checked" className="!mb-1">
                        <Switch />
                      </Form.Item>
                      <Form.Item name="allowAddSign" label="允许加签" valuePropName="checked" className="!mb-1">
                        <Switch />
                      </Form.Item>
                    </div>

                    <Form.Item name="ccUserIdsText" label="节点通过后自动抄送用户 ID（可选）">
                      <Input placeholder="例如：9001, 9002" />
                    </Form.Item>
                  </>
                )}

                {selectedEl.type === 'bpmn:ServiceTask' && (
                  <Form.Item name="ccUserIdsText" label="抄送用户 ID 列表（逗号分隔）">
                    <Input placeholder="例如：9001, 9002" />
                  </Form.Item>
                )}

                {selectedEl.type === 'bpmn:SequenceFlow' && (
                  <>
                    <Alert
                      type="warning"
                      showIcon
                      className="!mb-3"
                      message="仅允许白名单变量条件表达式（durationHours / requestType / riskLevel / targetId），禁止脚本调用。"
                    />
                    <div className="grid grid-cols-3 gap-1.5 mb-2">
                      <Form.Item name="conditionField" label="变量" className="!mb-1">
                        <Select
                          options={[
                            { value: 'durationHours', label: '申请时长' },
                            { value: 'requestType', label: '申请类型' },
                            { value: 'riskLevel', label: '风险等级' },
                          ]}
                        />
                      </Form.Item>
                      <Form.Item name="conditionOp" label="比较" className="!mb-1">
                        <Select
                          options={[
                            { value: '>', label: '>' },
                            { value: '>=', label: '>=' },
                            { value: '<=', label: '<=' },
                            { value: '==', label: '==' },
                            { value: '!=', label: '!=' },
                          ]}
                        />
                      </Form.Item>
                      <Form.Item name="conditionValue" label="阈值" className="!mb-1">
                        <Input placeholder="168 / HIGH" />
                      </Form.Item>
                    </div>
                    <Button block size="small" className="mb-2" onClick={handleBuildCondition}>
                      生成合规条件表达式
                    </Button>
                    <Form.Item name="conditionRaw" label="条件表达式（JUEL 白名单）">
                      <Input.TextArea rows={2} placeholder="例如：${durationHours > 168}" />
                    </Form.Item>
                  </>
                )}
              </Form>
            )}
          </div>
        </div>
      </div>
    )
  },
)
