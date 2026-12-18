import { useCallback, useEffect, useState } from 'react'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  EyeOutlined,
  PlusOutlined,
  ReloadOutlined,
  RollbackOutlined,
  StopOutlined,
  SwapOutlined,
  UserAddOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Badge,
  Button,
  Card,
  Descriptions,
  Drawer,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Radio,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Timeline,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import {
  cancelApprovalRequest,
  listApprovalRequests,
  resubmitApprovalRequest,
  submitApprovalRequest,
} from '@/api/identity/approvals'
import {
  cancelLeaveRequest,
  decideLeaveRequest,
  listLeaveRequests,
  type LeaveRequestItem,
} from '@/api/identity/leaveRequests'
import { listUserAssignments } from '@/api/identity/users'
import { getOrganizationTree } from '@/api/organization/organizations'
import {
  addSignWorkflowTask,
  approveWorkflowTask,
  getMyWorkflowInstanceDetail,
  getWorkflowInstanceDetail,
  listHandledWorkflowTasks,
  listMyCcRecords,
  listMySubmittedInstances,
  listPendingWorkflowTasks,
  listReturnableNodes,
  markCcRecordRead,
  previewWorkflowRoute,
  rejectWorkflowTask,
  returnWorkflowTask,
  transferWorkflowTask,
} from '@/api/workflow'
import { resolveErrorMessage } from '@/api/client/errors'
import { BpmnViewer } from '@/components/workflow/BpmnViewer'
import { LeaveApprovalFlowPanel } from '@/components/workflow/LeaveApprovalFlowPanel'
import { LEAVE_STATUS_META, LEAVE_TYPE_LABELS } from '@/components/workflow/leaveBpmn'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { useAuthStore } from '@/stores/auth'
import { dayjs } from '@/utils/dayjs'
import type {
  ApprovalRequestType,
  ApprovalStatus,
  CreateApprovalRequestCommand,
  PermissionApprovalRequestItem,
  UserAssignmentItem,
} from '@/types/identity'
import type { DepartmentNode } from '@/types/organization'
import type {
  AddSignMode,
  ReturnableNode,
  ReturnTargetType,
  RoutePreviewResult,
  WorkflowCcItem,
  WorkflowInstanceDetail,
  WorkflowInstanceItem,
  WorkflowTaskItem,
} from '@/types/workflow'

const STATUS_TAG_MAP: Record<string, { color: string; label: string }> = {
  SUBMITTING: { color: 'default', label: '提交中（待流程受理）' },
  PENDING: { color: 'processing', label: '待审批' },
  IN_PROGRESS: { color: 'processing', label: '审批流转中' },
  RETURNED_FOR_REVISION: { color: 'warning', label: '已退回待修改' },
  APPROVED: { color: 'success', label: '已批准生效' },
  REJECTED: { color: 'error', label: '已驳回' },
  CANCELLED: { color: 'default', label: '已撤回' },
  GRANT_BLOCKED_SOD: { color: 'magenta', label: '终审 SoD 阻断' },
}

const REQUEST_TYPE_LABELS: Record<string, string> = {
  ROLE_ASSIGN: '租户角色授权',
  TEAM_ROLE_ASSIGN: '团队角色授权',
  RESOURCE_SHARE: '资源实例共享',
}

const ACTION_LABELS: Record<string, { color: string; label: string }> = {
  SUBMIT: { color: 'blue', label: '发起申请' },
  APPROVE: { color: 'green', label: '同意' },
  REJECT: { color: 'red', label: '驳回终止' },
  RETURN: { color: 'orange', label: '退回' },
  RESUBMIT: { color: 'cyan', label: '修改重提' },
  CANCEL: { color: 'default', label: '撤回取消' },
  TRANSFER: { color: 'purple', label: '转办' },
  BEFORE_ADD_SIGN: { color: 'geekblue', label: '前加签' },
  AFTER_ADD_SIGN: { color: 'geekblue', label: '后加签' },
  RESOLVE_ADD_SIGN: { color: 'lime', label: '加签确认' },
  CC: { color: 'gold', label: '抄送知会' },
  TIMEOUT_REMIND: { color: 'volcano', label: '超时催办' },
  TIMEOUT_REJECT: { color: 'red', label: '超时自动驳回' },
}

export default function ApprovalsPage() {
  const { message } = App.useApp()
  const user = useAuthStore((s) => s.user)
  const tenantId = user?.tenantId ?? ''
  const currentUserId = user?.userId || ''
  const { hasOperation } = usePageSchema('identity-approvals')

  const [loading, setLoading] = useState(false)
  const [pendingTasks, setPendingTasks] = useState<WorkflowTaskItem[]>([])
  const [handledTasks, setHandledTasks] = useState<WorkflowTaskItem[]>([])
  const [mySubmitted, setMySubmitted] = useState<WorkflowInstanceItem[]>([])
  const [myCc, setMyCc] = useState<WorkflowCcItem[]>([])
  const [allRequests, setAllRequests] = useState<PermissionApprovalRequestItem[]>([])
  const [leaveRequests, setLeaveRequests] = useState<LeaveRequestItem[]>([])
  const [leaveDetail, setLeaveDetail] = useState<LeaveRequestItem | null>(null)
  const [urgedLeaveIds, setUrgedLeaveIds] = useState<Record<string, string>>({})

  // 发起申请抽屉 + 路由预览
  const [createOpen, setCreateOpen] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [createForm] = Form.useForm<CreateApprovalRequestCommand>()
  const [routePreview, setRoutePreview] = useState<RoutePreviewResult | null>(null)
  const [myAssignments, setMyAssignments] = useState<UserAssignmentItem[]>([])
  const [deptNameMap, setDeptNameMap] = useState<Record<string, string>>({})

  // 审批详情 + BPMN 实时高亮抽屉
  const [detailOpen, setDetailOpen] = useState(false)
  const [detailLoading, setDetailLoading] = useState(false)
  const [instanceDetail, setInstanceDetail] = useState<WorkflowInstanceDetail | null>(null)

  // 任务操作弹窗：approve / reject / return / transfer / add-sign
  const [actionModal, setActionModal] = useState<
    null | { type: 'approve' | 'reject' | 'return' | 'transfer' | 'add-sign'; task: WorkflowTaskItem }
  >(null)
  const [returnableNodes, setReturnableNodes] = useState<ReturnableNode[]>([])
  const [actionSubmitting, setActionSubmitting] = useState(false)
  const [actionForm] = Form.useForm<{
    comment?: string
    targetType?: ReturnTargetType
    targetActivityId?: string
    targetUserId?: string
    addSignMode?: AddSignMode
    additionalUserIdsText?: string
  }>()

  // 发起人重提弹窗
  const [resubmitTarget, setResubmitTarget] = useState<WorkflowInstanceItem | null>(null)
  const [resubmitSubmitting, setResubmitSubmitting] = useState(false)
  const [resubmitForm] = Form.useForm<{ justification: string; durationHours: number }>()

  const fetchAll = useCallback(async () => {
    if (!tenantId || !currentUserId) return
    setLoading(true)
    try {
      const results = await Promise.allSettled([
        listPendingWorkflowTasks(tenantId, currentUserId),
        listHandledWorkflowTasks(tenantId, currentUserId),
        listMySubmittedInstances(tenantId, currentUserId),
        listMyCcRecords(tenantId, currentUserId),
        listApprovalRequests(tenantId),
        listLeaveRequests({ page: 1, pageSize: 100 }),
      ])
      const [pRes, hRes, sRes, cRes, aRes, lRes] = results
      if (pRes.status === 'fulfilled') setPendingTasks(pRes.value)
      if (hRes.status === 'fulfilled') setHandledTasks(hRes.value)
      if (sRes.status === 'fulfilled') setMySubmitted(sRes.value)
      if (cRes.status === 'fulfilled') setMyCc(cRes.value)
      if (aRes.status === 'fulfilled') setAllRequests(aRes.value)
      if (lRes.status === 'fulfilled') setLeaveRequests(lRes.value.items)

      const firstRejected = results.find(
        (r): r is PromiseRejectedResult => r.status === 'rejected',
      )
      if (firstRejected) {
        message.warning(`部分审批工作台数据加载失败：${resolveErrorMessage(firstRejected.reason)}`)
      }
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setLoading(false)
    }
  }, [tenantId, currentUserId, message])

  useEffect(() => {
    void fetchAll()
  }, [fetchAll])

  const triggerRoutePreview = useCallback(
    async (requestType?: string, durationHours?: number, targetId?: string) => {
      if (!requestType) return
      try {
        const res = await previewWorkflowRoute({
          tenantId,
          requestType,
          durationHours: durationHours || 168,
          targetId: targetId || undefined,
        })
        setRoutePreview(res)
      } catch {
        setRoutePreview(null)
      }
    },
    [tenantId],
  )

  const handleSubmitRequest = async () => {
    if (!tenantId || !currentUserId) return
    try {
      const values = await createForm.validateFields()
      setSubmitting(true)
      const created = await submitApprovalRequest({
        ...values,
        tenantId,
        applicantUserId: values.applicantUserId || currentUserId,
      })
      message.success(`权限申请单 #${created.id} 已提交并启动 Flowable 多级审批流`)
      setCreateOpen(false)
      createForm.resetFields()
      setRoutePreview(null)
      void fetchAll()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setSubmitting(false)
    }
  }

  const openDetail = async (businessKey: string, scope: 'participant' | 'admin' = 'participant') => {
    setDetailOpen(true)
    setDetailLoading(true)
    try {
      const detail =
        scope === 'admin'
          ? await getWorkflowInstanceDetail(tenantId, businessKey)
          : await getMyWorkflowInstanceDetail(tenantId, businessKey, currentUserId)
      setInstanceDetail(detail)
    } catch (error) {
      message.error(resolveErrorMessage(error))
      setInstanceDetail(null)
    } finally {
      setDetailLoading(false)
    }
  }

  const openTaskAction = async (
    type: 'approve' | 'reject' | 'return' | 'transfer' | 'add-sign',
    task: WorkflowTaskItem,
  ) => {
    actionForm.resetFields()
    if (type === 'return') {
      actionForm.setFieldsValue({ targetType: 'PREVIOUS_NODE' })
      try {
        const nodes = await listReturnableNodes(tenantId, task.taskId)
        setReturnableNodes(nodes)
      } catch {
        setReturnableNodes([])
      }
    } else if (type === 'add-sign') {
      actionForm.setFieldsValue({ addSignMode: 'BEFORE' })
    }
    setActionModal({ type, task })
  }

  const handleConfirmTaskAction = async () => {
    if (!actionModal || !currentUserId) return
    try {
      const values = await actionForm.validateFields()
      setActionSubmitting(true)
      const { type, task } = actionModal

      if (type === 'approve') {
        await approveWorkflowTask(task.taskId, {
          tenantId,
          operatorUserId: currentUserId,
          comment: values.comment,
        })
        message.success('已同意当前节点审批')
      } else if (type === 'reject') {
        await rejectWorkflowTask(task.taskId, {
          tenantId,
          operatorUserId: currentUserId,
          comment: values.comment,
        })
        message.success('已驳回并终止流程')
      } else if (type === 'return') {
        await returnWorkflowTask(task.taskId, {
          tenantId,
          operatorUserId: currentUserId,
          targetType: values.targetType || 'PREVIOUS_NODE',
          targetActivityId: values.targetActivityId,
          comment: values.comment,
        })
        message.success('已执行退回操作')
      } else if (type === 'transfer') {
        await transferWorkflowTask(task.taskId, {
          tenantId,
          operatorUserId: currentUserId,
          targetUserId: values.targetUserId!.trim(),
          comment: values.comment,
        })
        message.success('任务已转办')
      } else if (type === 'add-sign') {
        const ids = (values.additionalUserIdsText || '')
          .split(/[,，\s]+/)
          .map((s) => s.trim())
          .filter((s) => /^\d+$/.test(s))
        if (ids.length === 0) {
          message.warning('请输入至少一个有效的数字用户 ID')
          return
        }
        await addSignWorkflowTask(task.taskId, {
          tenantId,
          operatorUserId: currentUserId,
          mode: values.addSignMode || 'BEFORE',
          additionalUserIds: ids,
          comment: values.comment,
        })
        message.success(values.addSignMode === 'AFTER' ? '已动态注入后加签审批节点' : '已发起前加签')
      }

      setActionModal(null)
      void fetchAll()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setActionSubmitting(false)
    }
  }

  const handleConfirmResubmit = async () => {
    if (!resubmitTarget || !currentUserId) return
    try {
      const values = await resubmitForm.validateFields()
      setResubmitSubmitting(true)
      await resubmitApprovalRequest(resubmitTarget.businessKey, {
        tenantId,
        applicantUserId: currentUserId,
        justification: values.justification,
        durationHours: values.durationHours,
      })
      message.success('已修改并重新提交审批')
      setResubmitTarget(null)
      void fetchAll()
    } catch (error) {
      if (error && typeof error === 'object' && 'errorFields' in error) return
      message.error(resolveErrorMessage(error))
    } finally {
      setResubmitSubmitting(false)
    }
  }

  const handleCancelSubmitted = async (businessKey: string) => {
    try {
      await cancelApprovalRequest(businessKey, {
        tenantId,
        applicantUserId: currentUserId,
        reason: '申请人主动撤回',
      })
      message.success(`申请 #${businessKey} 已撤回`)
      void fetchAll()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const pendingColumns: ColumnsType<WorkflowTaskItem> = [
    {
      title: '申请单号',
      dataIndex: 'businessKey',
      width: 160,
      render: (k: string | null) => (k ? <Typography.Text copyable>{k}</Typography.Text> : '-'),
    },
    {
      title: '当前审批节点',
      dataIndex: 'activityName',
      width: 170,
      render: (name: string, t) => (
        <Space direction="vertical" size={2}>
          <span className="font-medium text-slate-800">{name}</span>
          <Space size={4}>
            <Tag color="blue">{t.approvalMode}</Tag>
            {t.delegationState === 'PENDING' && <Tag color="geekblue">前加签核查</Tag>}
          </Space>
        </Space>
      ),
    },
    {
      title: '申请内容',
      key: 'target',
      render: (_, t) => (
        <div>
          <Tag>{REQUEST_TYPE_LABELS[t.requestType ?? ''] ?? t.requestType ?? '-'}</Tag>
          <span className="font-medium">{t.targetName ?? '-'}</span>
          <div className="text-xs text-slate-500 mt-0.5">
            申请人: {t.applicantUserId ?? '-'} · 时长: {t.durationHours}h · 理由: {t.justification ?? '-'}
          </div>
        </div>
      ),
    },
    {
      title: '到达时间',
      dataIndex: 'createdAt',
      width: 165,
      render: (v: string | null) => (v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 340,
      render: (_, task) => (
        <Space size="small" wrap>
          {task.businessKey && (
            <Button size="small" icon={<EyeOutlined />} onClick={() => void openDetail(task.businessKey!)}>
              进度图
            </Button>
          )}
          {hasOperation('approval:approve') && (
            <Button
              size="small"
              type="primary"
              icon={<CheckCircleOutlined />}
              onClick={() => void openTaskAction('approve', task)}
            >
              同意
            </Button>
          )}
          {hasOperation('approval:reject') && (
            <Button
              size="small"
              danger
              icon={<CloseCircleOutlined />}
              onClick={() => void openTaskAction('reject', task)}
            >
              驳回
            </Button>
          )}
          {task.allowReturn && (
            <Button size="small" icon={<RollbackOutlined />} onClick={() => void openTaskAction('return', task)}>
              退回
            </Button>
          )}
          {task.allowTransfer && (
            <Button size="small" icon={<SwapOutlined />} onClick={() => void openTaskAction('transfer', task)}>
              转办
            </Button>
          )}
          {task.allowAddSign && (
            <Button size="small" icon={<UserAddOutlined />} onClick={() => void openTaskAction('add-sign', task)}>
              加签
            </Button>
          )}
        </Space>
      ),
    },
  ]

  const submittedColumns: ColumnsType<WorkflowInstanceItem> = [
    {
      title: '申请单号',
      dataIndex: 'businessKey',
      width: 160,
      render: (v: string) => <Typography.Text copyable>{v}</Typography.Text>,
    },
    {
      title: '匹配审批流',
      key: 'wf',
      width: 180,
      render: (_, r) => (
        <Space size={4}>
          <Typography.Text code>{r.workflowKey}</Typography.Text>
          <Tag>v{r.workflowVersion}</Tag>
        </Space>
      ),
    },
    {
      title: '申请类型 / 目标',
      key: 'target',
      render: (_, r) => (
        <div>
          <Tag color="blue">{REQUEST_TYPE_LABELS[r.requestType] ?? r.requestType}</Tag>
          <span className="font-medium">{r.targetName}</span>
          <div className="text-xs text-slate-500 mt-0.5">{r.justification}</div>
        </div>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 130,
      render: (s: string) => {
        const meta = STATUS_TAG_MAP[s] ?? { color: 'default', label: s }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '发起时间',
      dataIndex: 'startedAt',
      width: 165,
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 220,
      render: (_, r) => (
        <Space size="small">
          <Button size="small" icon={<EyeOutlined />} onClick={() => void openDetail(r.businessKey)}>
            流程图与轨迹
          </Button>
          {r.status === 'RETURNED_FOR_REVISION' && (
            <Button
              size="small"
              type="primary"
              onClick={() => {
                setResubmitTarget(r)
                resubmitForm.setFieldsValue({
                  justification: r.justification,
                  durationHours: r.durationHours,
                })
              }}
            >
              修改重提
            </Button>
          )}
          {(r.status === 'IN_PROGRESS' || r.status === 'RETURNED_FOR_REVISION') && (
            <Popconfirm
              title="确认撤回该审批申请？"
              description="撤回后当前审批流程将立即终止。"
              okText="确认撤回"
              cancelText="取消"
              okButtonProps={{ danger: true }}
              onConfirm={() => void handleCancelSubmitted(r.businessKey)}
            >
              <Button size="small" danger icon={<StopOutlined />}>
                撤回
              </Button>
            </Popconfirm>
          )}
        </Space>
      ),
    },
  ]

  const handledColumns: ColumnsType<WorkflowTaskItem> = [
    { title: '申请单号', dataIndex: 'businessKey', width: 160 },
    { title: '处理节点', dataIndex: 'activityName', width: 160 },
    { title: '申请目标', dataIndex: 'targetName', width: 180 },
    { title: '申请人 ID', dataIndex: 'applicantUserId', width: 130 },
    {
      title: '办结时间',
      dataIndex: 'endTime',
      width: 170,
      render: (v?: string | null) => (v ? dayjs(v).format('YYYY-MM-DD HH:mm:ss') : '-'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 120,
      render: (_, r) =>
        r.businessKey ? (
          <Button size="small" icon={<EyeOutlined />} onClick={() => void openDetail(r.businessKey!)}>
            查看轨迹
          </Button>
        ) : null,
    },
  ]

  const ccColumns: ColumnsType<WorkflowCcItem> = [
    { title: '申请单号', dataIndex: 'businessKey', width: 160 },
    { title: '抄送节点', dataIndex: 'activityName', width: 180 },
    {
      title: '阅读状态',
      dataIndex: 'readStatus',
      width: 110,
      render: (s: string) => <Tag color={s === 'UNREAD' ? 'gold' : 'default'}>{s === 'UNREAD' ? '未读' : '已读'}</Tag>,
    },
    {
      title: '抄送时间',
      dataIndex: 'createdAt',
      width: 170,
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 190,
      render: (_, r) => (
        <Space size="small">
          <Button size="small" icon={<EyeOutlined />} onClick={() => void openDetail(r.businessKey)}>
            查看详情
          </Button>
          {r.readStatus === 'UNREAD' && (
            <Button
              size="small"
              onClick={async () => {
                try {
                  await markCcRecordRead(tenantId, r.id, currentUserId)
                  setMyCc((prev) =>
                    prev.map((item) => (item.id === r.id ? { ...item, readStatus: 'READ' } : item)),
                  )
                } catch (err) {
                  message.error(resolveErrorMessage(err))
                }
              }}
            >
              标为已读
            </Button>
          )}
        </Space>
      ),
    },
  ]

  const allReqColumns: ColumnsType<PermissionApprovalRequestItem> = [
    {
      title: '申请单 ID',
      dataIndex: 'id',
      width: 160,
      render: (id: string) => <Typography.Text copyable>{id}</Typography.Text>,
    },
    { title: '申请人 ID', dataIndex: 'applicantUserId', width: 120 },
    {
      title: '申请类型',
      dataIndex: 'requestType',
      width: 140,
      render: (t: ApprovalRequestType) => <Tag color="blue">{REQUEST_TYPE_LABELS[t] ?? t}</Tag>,
    },
    { title: '目标名称', dataIndex: 'targetName', width: 160 },
    {
      title: '审批流',
      key: 'wf',
      width: 160,
      render: (_, r) => (r.workflowKey ? <Tag color="purple">{r.workflowKey} v{r.workflowVersion}</Tag> : '-'),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 130,
      render: (s: ApprovalStatus) => {
        const meta = STATUS_TAG_MAP[s] ?? { color: 'default', label: s }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '提交时间',
      dataIndex: 'createdAt',
      width: 165,
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
    {
      title: '详情',
      key: 'detail',
      width: 110,
      render: (_, r) =>
        r.processInstanceId ? (
          <Button size="small" icon={<EyeOutlined />} onClick={() => void openDetail(r.id, 'admin')}>
            进度图
          </Button>
        ) : (
          '-'
        ),
    },
  ]

  const unreadCcCount = myCc.filter((c) => c.readStatus === 'UNREAD').length
  const watchedReturnTarget = Form.useWatch('targetType', actionForm)

  const pendingLeaveTasks = leaveRequests.filter(
    (r) => r.status === 'PENDING_APPROVAL' && Boolean(currentUserId) && String(r.applicantUserId) !== String(currentUserId),
  )
  const myLeaveRequests = leaveRequests.filter(
    (r) => Boolean(currentUserId) && String(r.applicantUserId) === String(currentUserId),
  )
  const handledLeaveRequests = leaveRequests.filter(
    (r) =>
      (r.status === 'APPROVED' || r.status === 'REJECTED') &&
      Boolean(currentUserId) &&
      String(r.applicantUserId) !== String(currentUserId),
  )

  const handleLeaveDecision = (record: LeaveRequestItem, decision: 'APPROVED' | 'REJECTED') => {
    const isApprove = decision === 'APPROVED'
    Modal.confirm({
      title: isApprove ? '确认同意请假申请' : '确认驳回请假申请',
      content: `请假业务单 ${record.id}（${LEAVE_TYPE_LABELS[record.leaveType] ?? record.leaveType} · ${record.startDate} ~ ${record.endDate} · ${record.workingDays} 工作日）`,
      okText: isApprove ? '确认同意' : '确认驳回',
      onOk: async () => {
        try {
          await decideLeaveRequest(record.id, decision)
          message.success(isApprove ? '已同意请假申请' : '已驳回请假申请')
          setLeaveDetail(null)
          await fetchAll()
        } catch (error) {
          message.error(resolveErrorMessage(error))
        }
      },
    })
  }

  const handleLeaveUrge = (record: LeaveRequestItem) => {
    const ts = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    setUrgedLeaveIds((prev) => ({ ...prev, [record.id]: ts }))
    message.success(`已向审批人发送催办提醒（${ts}）`)
  }

  const handleLeaveCancel = async (record: LeaveRequestItem) => {
    try {
      await cancelLeaveRequest(record.id)
      message.success('已撤销请假申请')
      setLeaveDetail(null)
      await fetchAll()
    } catch (error) {
      message.error(resolveErrorMessage(error))
    }
  }

  const buildLeaveColumns = (mode: 'pending' | 'submitted' | 'handled' | 'all'): ColumnsType<LeaveRequestItem> => [
    {
      title: '业务单号',
      dataIndex: 'id',
      width: 175,
      render: (id: string) => <Typography.Text copyable>{id}</Typography.Text>,
    },
    {
      title: '业务类型',
      key: 'bizType',
      width: 110,
      render: () => <Tag color="cyan">请假申请</Tag>,
    },
    {
      title: '业务数据摘要',
      key: 'summary',
      render: (_, r) => (
        <Space size={6} wrap>
          <Tag>{LEAVE_TYPE_LABELS[r.leaveType] ?? r.leaveType}</Tag>
          <span>{r.startDate} ~ {r.endDate}</span>
          <Tag color="blue">{r.workingDays} 工作日</Tag>
          <Typography.Text type="secondary">{r.reason}</Typography.Text>
        </Space>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (s: LeaveRequestItem['status']) => {
        const meta = LEAVE_STATUS_META[s] ?? { color: 'default', label: s }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '提交时间',
      dataIndex: 'createdAt',
      width: 165,
      render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss'),
    },
    {
      title: '操作',
      key: 'actions',
      width: 280,
      render: (_, r) => {
        const isSelf = Boolean(currentUserId) && String(r.applicantUserId) === String(currentUserId)
        const canApprove = Boolean(currentUserId) && String(r.applicantUserId) !== String(currentUserId)
        return (
          <Space size="small" wrap>
            <Button size="small" icon={<EyeOutlined />} onClick={() => setLeaveDetail(r)}>
              业务详情/流程图
            </Button>
            {mode !== 'handled' && r.status === 'PENDING_APPROVAL' && canApprove && (
              <>
                {hasOperation('approval:approve') && (
                  <Button size="small" type="primary" onClick={() => handleLeaveDecision(r, 'APPROVED')}>
                    同意
                  </Button>
                )}
                {hasOperation('approval:reject') && (
                  <Button size="small" danger onClick={() => handleLeaveDecision(r, 'REJECTED')}>
                    驳回
                  </Button>
                )}
              </>
            )}
            {mode === 'submitted' && r.status === 'PENDING_APPROVAL' && isSelf && (
              <>
                <Button size="small" onClick={() => handleLeaveUrge(r)}>
                  {urgedLeaveIds[r.id] ? `已催办(${urgedLeaveIds[r.id]})` : '催办'}
                </Button>
                {hasOperation('approval:cancel') && (
                  <Popconfirm title="确认撤销该请假申请？" onConfirm={() => void handleLeaveCancel(r)}>
                    <Button size="small" danger>
                      撤销
                    </Button>
                  </Popconfirm>
                )}
              </>
            )}
          </Space>
        )
      },
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <Typography.Title level={4} className="!mb-1">
            统一审批工作台（Flowable 多级审批链）
          </Typography.Title>
          <Typography.Text type="secondary">
            所有待审批业务统一入口（权限审批 / 请假审批等），点击即可查看关联业务表数据与 BPMN 2.0 审批流程图，内置双重 SoD 防自审拦截。
          </Typography.Text>
        </div>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => void fetchAll()} loading={loading}>
            刷新
          </Button>
          {hasOperation('approval:submit') && (
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={() => {
                createForm.setFieldsValue({
                  applicantUserId: currentUserId,
                  applicantDepartmentId: undefined,
                  requestType: 'ROLE_ASSIGN',
                  durationHours: 168,
                })
                setCreateOpen(true)
                void triggerRoutePreview('ROLE_ASSIGN', 168)
                if (tenantId && currentUserId) {
                  Promise.all([
                    listUserAssignments(currentUserId, tenantId, false).catch(() => []),
                    getOrganizationTree(tenantId).catch(() => []),
                  ]).then(([list, tree]) => {
                    const names: Record<string, string> = {}
                    const walk = (nodes: DepartmentNode[]) => {
                      for (const n of nodes) {
                        names[n.id] = n.name
                        if (n.children?.length) walk(n.children)
                      }
                    }
                    walk(tree)
                    setDeptNameMap(names)
                    setMyAssignments(list)
                    const primary = list.find((a) => a.isPrimary)
                    if (primary) {
                      createForm.setFieldValue('applicantDepartmentId', primary.departmentId)
                    }
                  })
                }
              }}
            >
              发起权限申请
            </Button>
          )}
        </Space>
      </div>

      <Card className="rounded-2xl shadow-sm">
        <Tabs
          items={[
            {
              key: 'pending',
              label: (
                <Space size={6}>
                  <span>待我审批</span>
                  <Badge count={pendingTasks.length + pendingLeaveTasks.length} showZero color="#2563eb" />
                </Space>
              ),
              children: (
                <div className="space-y-4">
                  {pendingLeaveTasks.length > 0 && (
                    <Card size="small" title={`业务请假待审批 (${pendingLeaveTasks.length})`}>
                      <Table<LeaveRequestItem>
                        rowKey="id"
                        size="small"
                        loading={loading}
                        columns={buildLeaveColumns('pending')}
                        dataSource={pendingLeaveTasks}
                        pagination={false}
                        scroll={{ x: 960 }}
                      />
                    </Card>
                  )}
                  {(pendingTasks.length > 0 || pendingLeaveTasks.length === 0) && (
                    <Table<WorkflowTaskItem>
                      rowKey="taskId"
                      loading={loading}
                      columns={pendingColumns}
                      dataSource={pendingTasks}
                      scroll={{ x: 1050 }}
                      locale={{ emptyText: <Empty description="暂无待您处理的审批任务" /> }}
                    />
                  )}
                </div>
              ),
            },
            {
              key: 'submitted',
              label: `我发起的 (${mySubmitted.length + myLeaveRequests.length})`,
              children: (
                <div className="space-y-4">
                  {myLeaveRequests.length > 0 && (
                    <Card size="small" title={`我发起的请假申请 (${myLeaveRequests.length})`}>
                      <Table<LeaveRequestItem>
                        rowKey="id"
                        size="small"
                        loading={loading}
                        columns={buildLeaveColumns('submitted')}
                        dataSource={myLeaveRequests}
                        scroll={{ x: 960 }}
                      />
                    </Card>
                  )}
                  {(mySubmitted.length > 0 || myLeaveRequests.length === 0) && (
                    <Table<WorkflowInstanceItem>
                      rowKey="id"
                      loading={loading}
                      columns={submittedColumns}
                      dataSource={mySubmitted}
                      scroll={{ x: 1000 }}
                      locale={{ emptyText: <Empty description="暂无您发起的审批单" /> }}
                    />
                  )}
                </div>
              ),
            },
            {
              key: 'handled',
              label: `我已处理 (${handledTasks.length + handledLeaveRequests.length})`,
              children: (
                <div className="space-y-4">
                  {handledLeaveRequests.length > 0 && (
                    <Card size="small" title={`已处理请假申请 (${handledLeaveRequests.length})`}>
                      <Table<LeaveRequestItem>
                        rowKey="id"
                        size="small"
                        loading={loading}
                        columns={buildLeaveColumns('handled')}
                        dataSource={handledLeaveRequests}
                        scroll={{ x: 960 }}
                      />
                    </Card>
                  )}
                  {(handledTasks.length > 0 || handledLeaveRequests.length === 0) && (
                    <Table<WorkflowTaskItem>
                      rowKey="taskId"
                      loading={loading}
                      columns={handledColumns}
                      dataSource={handledTasks}
                      locale={{ emptyText: <Empty description="暂无已办记录" /> }}
                    />
                  )}
                </div>
              ),
            },
            {
              key: 'cc',
              label: (
                <Space size={6}>
                  <span>抄送我的</span>
                  <Badge count={unreadCcCount} color="#f59e0b" />
                </Space>
              ),
              children: (
                <Table<WorkflowCcItem>
                  rowKey="id"
                  loading={loading}
                  columns={ccColumns}
                  dataSource={myCc}
                  locale={{ emptyText: <Empty description="暂无抄送记录" /> }}
                />
              ),
            },
            {
              key: 'all',
              label: `全部申请单 (${allRequests.length + leaveRequests.length})`,
              children: (
                <div className="space-y-4">
                  {leaveRequests.length > 0 && (
                    <Card size="small" title={`请假业务申请单 (${leaveRequests.length})`}>
                      <Table<LeaveRequestItem>
                        rowKey="id"
                        size="small"
                        loading={loading}
                        columns={buildLeaveColumns('all')}
                        dataSource={leaveRequests}
                        scroll={{ x: 960 }}
                      />
                    </Card>
                  )}
                  {(allRequests.length > 0 || leaveRequests.length === 0) && (
                    <Table<PermissionApprovalRequestItem>
                      rowKey="id"
                      loading={loading}
                      columns={allReqColumns}
                      dataSource={allRequests}
                      scroll={{ x: 1000 }}
                      locale={{ emptyText: <Empty description="暂无申请记录" /> }}
                    />
                  )}
                </div>
              ),
            },
          ]}
        />
      </Card>

      {/* 发起权限申请抽屉 */}
      <Drawer
        title="发起权限申请（含审批链路 Fail-Closed 预览）"
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        width={540}
        destroyOnClose
        footer={
          <div className="flex justify-end gap-2">
            <Button onClick={() => setCreateOpen(false)}>取消</Button>
            <Button
              type="primary"
              loading={submitting}
              disabled={routePreview !== null && !routePreview.matched}
              onClick={() => void handleSubmitRequest()}
            >
              提交审批申请
            </Button>
          </div>
        }
      >
        <Form
          form={createForm}
          layout="vertical"
          onValuesChange={(_, all) => {
            void triggerRoutePreview(all.requestType, all.durationHours, all.targetId)
          }}
        >
          <Form.Item name="applicantUserId" label="申请人 ID" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          {myAssignments.length > 0 && (
            <Form.Item
              name="applicantDepartmentId"
              label="业务发起部门（决定主管审批路由，缺省使用主部门）"
            >
              <Select
                allowClear
                placeholder="默认按主部门路由"
                options={myAssignments.map((a) => ({
                  value: a.departmentId,
                  label: `${deptNameMap[a.departmentId] ?? `部门 #${a.departmentId}`} [${
                    a.assignmentType === 'PRIMARY'
                      ? '主部门'
                      : a.assignmentType === 'TEMPORARY'
                        ? '借调'
                        : '兼职'
                  }]`,
                }))}
              />
            </Form.Item>
          )}
          <Form.Item name="requestType" label="申请类型" rules={[{ required: true }]}>
            <Select
              options={[
                { value: 'ROLE_ASSIGN', label: '租户角色授权 (ROLE_ASSIGN)' },
                { value: 'TEAM_ROLE_ASSIGN', label: '团队角色授权 (TEAM_ROLE_ASSIGN)' },
                { value: 'RESOURCE_SHARE', label: '资源实例共享 (RESOURCE_SHARE)' },
              ]}
            />
          </Form.Item>
          <Form.Item name="targetId" label="目标角色 / 团队角色 / 资源 ID" rules={[{ required: true }]}>
            <Input placeholder="输入 64 位数字 ID" />
          </Form.Item>
          <Form.Item name="targetName" label="目标名称" rules={[{ required: true }]}>
            <Input placeholder="例如：生产运维角色" />
          </Form.Item>
          <Form.Item name="durationHours" label="申请有效期（小时，>168h 视为高风险）" rules={[{ required: true }]}>
            <InputNumber min={1} max={8760} className="w-full" />
          </Form.Item>
          <Form.Item name="justification" label="申请理由" rules={[{ required: true }]}>
            <Input.TextArea rows={3} placeholder="请说明业务背景与最小权限必要性" />
          </Form.Item>
        </Form>

        {routePreview && (
          <div className="mt-4">
            {routePreview.matched ? (
              <Alert
                type="success"
                showIcon
                message={`已命中审批流：${routePreview.routeName} (${routePreview.modelKey})`}
                description={
                  <div className="mt-1 space-y-1 text-xs">
                    {routePreview.nodes.map((n, i) => (
                      <div key={n.activityId}>
                        {i + 1}. <b>{n.activityName}</b>（{n.nodeType === 'CC' ? '自动抄送' : `${n.approvalMode} · ${n.assigneeStrategy}`}）
                      </div>
                    ))}
                  </div>
                }
              />
            ) : (
              <Alert
                type="error"
                showIcon
                message="未配置激活审批流程 — 严格 Fail-Closed 禁止提交"
                description={routePreview.blockReason || '请联系管理员在「审批流程配置」中发布并绑定该申请类型的 BPMN 流程。'}
              />
            )}
          </div>
        )}
      </Drawer>

      {/* 审批详情抽屉：实时 BPMN 高亮图 + 全链路操作时间轴 */}
      <Drawer
        title={
          instanceDetail
            ? `审批详情 #${instanceDetail.instance.businessKey}（${instanceDetail.instance.workflowKey} v${instanceDetail.instance.workflowVersion}）`
            : '审批流程详情'
        }
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
        width={880}
        loading={detailLoading}
      >
        {instanceDetail ? (
          <div className="space-y-4">
            <Descriptions bordered size="small" column={2}>
              <Descriptions.Item label="申请类型">
                {REQUEST_TYPE_LABELS[instanceDetail.instance.requestType] ?? instanceDetail.instance.requestType}
              </Descriptions.Item>
              <Descriptions.Item label="当前状态">
                <Tag color={STATUS_TAG_MAP[instanceDetail.instance.status]?.color ?? 'default'}>
                  {STATUS_TAG_MAP[instanceDetail.instance.status]?.label ?? instanceDetail.instance.status}
                </Tag>
              </Descriptions.Item>
              <Descriptions.Item label="目标权限">
                {instanceDetail.instance.targetName} ({instanceDetail.instance.targetId})
              </Descriptions.Item>
              <Descriptions.Item label="有效期">{instanceDetail.instance.durationHours} 小时</Descriptions.Item>
              <Descriptions.Item label="申请人 ID">{instanceDetail.instance.applicantUserId}</Descriptions.Item>
              <Descriptions.Item label="发起时间">
                {dayjs(instanceDetail.instance.startedAt).format('YYYY-MM-DD HH:mm:ss')}
              </Descriptions.Item>
              <Descriptions.Item label="申请理由" span={2}>
                {instanceDetail.instance.justification}
              </Descriptions.Item>
            </Descriptions>

            {instanceDetail.bpmnXml && (
              <BpmnViewer
                bpmnXml={instanceDetail.bpmnXml}
                highlight={instanceDetail.highlight}
                height={320}
              />
            )}

            <Card size="small" title="全链路审批轨迹">
              <Timeline
                items={instanceDetail.actionLogs.map((log) => {
                  const meta = ACTION_LABELS[log.actionType] ?? { color: 'blue', label: log.actionType }
                  return {
                    color: meta.color,
                    children: (
                      <div className="text-xs space-y-0.5">
                        <div className="flex items-center gap-2">
                          <Tag color={meta.color}>{meta.label}</Tag>
                          <span className="font-medium text-slate-800">{log.activityName || log.activityId}</span>
                          <span className="text-slate-400">
                            {dayjs(log.createdAt).format('YYYY-MM-DD HH:mm:ss')}
                          </span>
                        </div>
                        <div className="text-slate-600">
                          操作人 ID：{log.operatorUserId}
                          {log.targetUserId ? ` → 目标用户 ID：${log.targetUserId}` : ''}
                        </div>
                        {log.comment && <div className="text-slate-500">意见：{log.comment}</div>}
                      </div>
                    ),
                  }
                })}
              />
            </Card>
          </div>
        ) : (
          <Empty description="暂无流程实例详情" />
        )}
      </Drawer>

      {/* 任务处理弹窗（同意/驳回/退回/转办/前后加签） */}
      <Modal
        title={
          actionModal
            ? {
                approve: `同意审批：${actionModal.task.activityName}`,
                reject: `驳回并终止：${actionModal.task.activityName}`,
                return: `退回审批：${actionModal.task.activityName}`,
                transfer: `转办任务：${actionModal.task.activityName}`,
                'add-sign': `加签审批：${actionModal.task.activityName}`,
              }[actionModal.type]
            : ''
        }
        open={Boolean(actionModal)}
        onCancel={() => setActionModal(null)}
        confirmLoading={actionSubmitting}
        onOk={() => void handleConfirmTaskAction()}
      >
        <Form form={actionForm} layout="vertical" className="pt-2">
          {actionModal?.type === 'return' && (
            <>
              <Form.Item name="targetType" label="退回方式" rules={[{ required: true }]}>
                <Radio.Group>
                  <Radio value="PREVIOUS_NODE">退回上一级审批节点</Radio>
                  <Radio value="SPECIFIC_NODE">退回指定历史节点</Radio>
                  <Radio value="APPLICANT">退回发起人修改重提</Radio>
                </Radio.Group>
              </Form.Item>
              {watchedReturnTarget === 'SPECIFIC_NODE' && (
                <Form.Item
                  name="targetActivityId"
                  label="选择目标历史审批节点"
                  rules={[{ required: true, message: '请选择目标节点' }]}
                >
                  <Select
                    placeholder={returnableNodes.length === 0 ? '无可退回的历史审批节点' : '选择节点'}
                    options={returnableNodes.map((n) => ({
                      value: n.activityId,
                      label: `${n.activityName} (${n.activityId})`,
                    }))}
                  />
                </Form.Item>
              )}
            </>
          )}

          {actionModal?.type === 'transfer' && (
            <Form.Item
              name="targetUserId"
              label="转办目标审批人用户 ID（禁止转办给申请人本人）"
              rules={[
                { required: true, message: '请输入目标用户 ID' },
                { pattern: /^\d+$/, message: '请输入有效的数字用户 ID' },
              ]}
            >
              <Input placeholder="例如：20005" />
            </Form.Item>
          )}

          {actionModal?.type === 'add-sign' && (
            <>
              <Form.Item name="addSignMode" label="加签方式" rules={[{ required: true }]}>
                <Radio.Group>
                  <Radio value="BEFORE">前加签（先由加签人核查，再回到我审批）</Radio>
                  <Radio value="AFTER">后加签（我同意后，追加后续审批人）</Radio>
                </Radio.Group>
              </Form.Item>
              <Form.Item
                name="additionalUserIdsText"
                label="加签审批人用户 ID（多个用逗号分隔，禁止包含申请人）"
                rules={[{ required: true, message: '请输入加签审批人 ID' }]}
              >
                <Input placeholder="例如：30001, 30002" />
              </Form.Item>
            </>
          )}

          <Form.Item
            name="comment"
            label="审批意见 / 备注"
            rules={
              actionModal?.type === 'reject' || actionModal?.type === 'return'
                ? [{ required: true, message: '请填写驳回或退回原因' }]
                : []
            }
          >
            <Input.TextArea rows={3} placeholder="请输入处理意见..." />
          </Form.Item>
        </Form>
      </Modal>

      {/* 请假业务数据详情 + BPMN 2.0 实时流程图抽屉 */}
      <Drawer
        title="业务单据详情与 BPMN 审批流程图"
        open={Boolean(leaveDetail)}
        width={820}
        onClose={() => setLeaveDetail(null)}
        extra={
          leaveDetail &&
          leaveDetail.status === 'PENDING_APPROVAL' &&
          Boolean(currentUserId) ? (
            String(leaveDetail.applicantUserId) === String(currentUserId) ? (
              <Button type="primary" onClick={() => handleLeaveUrge(leaveDetail)}>
                {urgedLeaveIds[leaveDetail.id] ? `已催办(${urgedLeaveIds[leaveDetail.id]})` : '催办当前节点'}
              </Button>
            ) : (
              <Space>
                {hasOperation('approval:approve') && (
                  <Button type="primary" onClick={() => handleLeaveDecision(leaveDetail, 'APPROVED')}>
                    同意
                  </Button>
                )}
                {hasOperation('approval:reject') && (
                  <Button danger onClick={() => handleLeaveDecision(leaveDetail, 'REJECTED')}>
                    驳回
                  </Button>
                )}
              </Space>
            )
          ) : null
        }
      >
        {leaveDetail ? (
          <div className="space-y-4">
            <Descriptions bordered size="small" column={2} title="关联业务表数据（iam_leave_request）">
              <Descriptions.Item label="业务单号" span={2}>
                <Typography.Text copyable>{leaveDetail.id}</Typography.Text>
              </Descriptions.Item>
              <Descriptions.Item label="申请人 ID">{leaveDetail.applicantUserId}</Descriptions.Item>
              <Descriptions.Item label="请假类型">
                {LEAVE_TYPE_LABELS[leaveDetail.leaveType] ?? leaveDetail.leaveType}
              </Descriptions.Item>
              <Descriptions.Item label="起止日期">
                {leaveDetail.startDate} ~ {leaveDetail.endDate}
              </Descriptions.Item>
              <Descriptions.Item label="请假工作日">
                <Tag color="blue">{leaveDetail.workingDays} 工作日</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="请假事由" span={2}>
                {leaveDetail.reason}
              </Descriptions.Item>
              <Descriptions.Item label="当前业务状态" span={2}>
                <Tag color={LEAVE_STATUS_META[leaveDetail.status]?.color ?? 'default'}>
                  {LEAVE_STATUS_META[leaveDetail.status]?.label ?? leaveDetail.status}
                </Tag>
              </Descriptions.Item>
            </Descriptions>

            <LeaveApprovalFlowPanel
              record={leaveDetail}
              isSelf={Boolean(currentUserId) && String(leaveDetail.applicantUserId) === String(currentUserId)}
              urgedAt={urgedLeaveIds[leaveDetail.id]}
              onUrge={handleLeaveUrge}
              onApprove={hasOperation('approval:approve') ? (r) => handleLeaveDecision(r, 'APPROVED') : undefined}
              onReject={hasOperation('approval:reject') ? (r) => handleLeaveDecision(r, 'REJECTED') : undefined}
            />
          </div>
        ) : null}
      </Drawer>

      {/* 退回修改重提弹窗 */}
      <Modal
        title="修改申请并重新提交审批"
        open={Boolean(resubmitTarget)}
        confirmLoading={resubmitSubmitting}
        onCancel={() => setResubmitTarget(null)}
        onOk={() => void handleConfirmResubmit()}
      >
        <Form form={resubmitForm} layout="vertical" className="pt-2">
          <Form.Item name="durationHours" label="申请有效期（小时）" rules={[{ required: true }]}>
            <InputNumber min={1} max={8760} className="w-full" />
          </Form.Item>
          <Form.Item name="justification" label="更新后的申请理由" rules={[{ required: true }]}>
            <Input.TextArea rows={3} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
