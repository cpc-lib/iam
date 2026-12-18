import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  Alert,
  Button,
  Card,
  DatePicker,
  Descriptions,
  Drawer,
  Form,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  message,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import type { Dayjs } from 'dayjs'
import { useNavigate } from 'react-router-dom'
import { LeaveApprovalFlowPanel } from '@/components/workflow/LeaveApprovalFlowPanel'
import { LEAVE_STATUS_META, LEAVE_TYPE_LABELS } from '@/components/workflow/leaveBpmn'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { useAuthStore } from '@/stores/auth'
import { flattenNavItems, useNavigationStore } from '@/stores/navigation'
import {
  calculateWorkingDays,
  cancelLeaveRequest,
  decideLeaveRequest,
  listLeaveRequests,
  submitLeaveRequest,
  type LeaveRequestItem,
  type LeaveRequestStatus,
  type LeaveType,
} from '@/api/identity/leaveRequests'

const { Title, Text } = Typography
const { RangePicker } = DatePicker

const STATUS_META = LEAVE_STATUS_META

interface SubmitFormValues {
  leaveType: LeaveType
  dateRange: [Dayjs, Dayjs]
  reason: string
}

export default function LeaveRequestsPage() {
  const navigate = useNavigate()
  const currentUserId = useAuthStore((s) => s.user?.userId)
  const { hasOperation } = usePageSchema('identity-leave-requests')
  const navSchema = useNavigationStore((s) => s.schema)
  const canVisitWorkflowModels = useMemo(
    () => flattenNavItems(navSchema).some((item) => item.path === '/workflow/models'),
    [navSchema],
  )
  const [items, setItems] = useState<LeaveRequestItem[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [loading, setLoading] = useState(false)
  const [statusFilter, setStatusFilter] = useState<LeaveRequestStatus | undefined>(undefined)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [flowRecord, setFlowRecord] = useState<LeaveRequestItem | null>(null)
  const [urgedIds, setUrgedIds] = useState<Record<string, string>>({})
  const [form] = Form.useForm<SubmitFormValues>()
  const dateRange = Form.useWatch('dateRange', form)

  const workingDaysPreview = useMemo(() => {
    if (!dateRange || dateRange.length !== 2 || !dateRange[0] || !dateRange[1]) {
      return 0
    }
    return calculateWorkingDays(
      dateRange[0].format('YYYY-MM-DD'),
      dateRange[1].format('YYYY-MM-DD'),
    )
  }, [dateRange])

  const loadData = useCallback(async () => {
    setLoading(true)
    try {
      const res = await listLeaveRequests({
        status: statusFilter,
        page,
        pageSize: 20,
      })
      setItems(res.items)
      setTotal(res.total)
    } catch {
      message.error('加载请假单列表失败')
    } finally {
      setLoading(false)
    }
  }, [page, statusFilter])

  useEffect(() => {
    void loadData()
  }, [loadData])

  const handleSubmit = async (values: SubmitFormValues) => {
    const startDate = values.dateRange[0].format('YYYY-MM-DD')
    const endDate = values.dateRange[1].format('YYYY-MM-DD')
    const days = calculateWorkingDays(startDate, endDate)
    if (days <= 0) {
      message.warning('所选日期区间内不包含工作日（周一至周五）')
      return
    }
    setSubmitting(true)
    try {
      await submitLeaveRequest({
        leaveType: values.leaveType,
        startDate,
        endDate,
        reason: values.reason,
      })
      message.success(`请假单已提交（共 ${days} 个工作日）`)
      form.resetFields()
      setDrawerOpen(false)
      void loadData()
    } catch {
      message.error('提交请假单失败')
    } finally {
      setSubmitting(false)
    }
  }

  const handleCancel = (record: LeaveRequestItem) => {
    Modal.confirm({
      title: '确认撤销请假申请',
      content: `确定要撤销请假单 ${record.id}（${record.startDate} ~ ${record.endDate}，共 ${record.workingDays} 个工作日）吗？`,
      onOk: async () => {
        await cancelLeaveRequest(record.id)
        message.success('已撤销请假申请')
        await loadData()
      },
    })
  }

  const handleDecide = (record: LeaveRequestItem, decision: 'APPROVED' | 'REJECTED') => {
    const isApprove = decision === 'APPROVED'
    Modal.confirm({
      title: isApprove ? '确认同意请假申请' : '确认驳回请假申请',
      content: `请假单 ${record.id}（${record.startDate} ~ ${record.endDate}，共 ${record.workingDays} 个工作日）`,
      okText: isApprove ? '确认同意' : '确认驳回',
      onOk: async () => {
        await decideLeaveRequest(record.id, decision)
        message.success(isApprove ? '已同意请假申请' : '已驳回请假申请')
        await loadData()
      },
    })
  }

  const handleUrge = (record: LeaveRequestItem) => {
    Modal.confirm({
      title: '发送催办提醒',
      content: `确定向当前审批人（直属主管）催办请假单 ${record.id}（${record.startDate} ~ ${record.endDate}，${record.workingDays} 工作日）吗？`,
      okText: '立即催办',
      onOk: () => {
        const ts = new Date().toLocaleTimeString('zh-CN', { hour12: false })
        setUrgedIds((prev) => ({ ...prev, [record.id]: ts }))
        message.success(`已向直属主管发送催办提醒（${ts}）`)
      },
    })
  }

  const columns: ColumnsType<LeaveRequestItem> = [
    { title: '业务单号', dataIndex: 'id', width: 180 },
    {
      title: '请假类型',
      dataIndex: 'leaveType',
      width: 90,
      render: (val: LeaveType) => LEAVE_TYPE_LABELS[val] ?? val,
    },
    {
      title: '起止日期',
      key: 'dates',
      width: 200,
      render: (_, r) => `${r.startDate} ~ ${r.endDate}`,
    },
    {
      title: '请假天数（工作日）',
      dataIndex: 'workingDays',
      width: 140,
      render: (days: number) => <Tag color="blue">{days} 工作日</Tag>,
    },
    { title: '请假事由', dataIndex: 'reason', ellipsis: true },
    {
      title: '业务状态',
      dataIndex: 'status',
      width: 110,
      render: (status: LeaveRequestStatus) => {
        const meta = STATUS_META[status] ?? { label: status, color: 'default' }
        return <Tag color={meta.color}>{meta.label}</Tag>
      },
    },
    {
      title: '操作',
      key: 'actions',
      width: 320,
      render: (_, record) => {
        const hasCurrentUser = Boolean(currentUserId)
        const isSelf = hasCurrentUser && String(record.applicantUserId) === String(currentUserId)
        const canApproveOthers = hasCurrentUser && String(record.applicantUserId) !== String(currentUserId)
        return (
          <Space size="small" wrap>
            <Button type="link" size="small" onClick={() => setFlowRecord(record)}>
              查看流程图
            </Button>
            {record.status === 'PENDING_APPROVAL' ? (
              isSelf ? (
                <>
                  <Button type="link" size="small" onClick={() => handleUrge(record)}>
                    {urgedIds[record.id] ? `已催办(${urgedIds[record.id]})` : '催办'}
                  </Button>
                  {hasOperation('approval:cancel') && (
                    <Button type="link" size="small" onClick={() => handleCancel(record)}>
                      撤销
                    </Button>
                  )}
                </>
              ) : canApproveOthers ? (
                <>
                  {hasOperation('approval:approve') && (
                    <Button type="link" size="small" onClick={() => handleDecide(record, 'APPROVED')}>
                      同意
                    </Button>
                  )}
                  {hasOperation('approval:reject') && (
                    <Button type="link" danger size="small" onClick={() => handleDecide(record, 'REJECTED')}>
                      驳回
                    </Button>
                  )}
                </>
              ) : null
            ) : (
              <Text type="secondary">已完结</Text>
            )}
          </Space>
        )
      },
    },
  ]

  return (
    <div className="space-y-4">
      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <Title level={4} style={{ margin: 0 }}>
              请假申请管理
            </Title>
            <Text type="secondary">
              请假天数按工作日（周一至周五，自动排除周六与周日）计算；业务请假表仅保留请假业务字段，与审批流引擎完全物理隔离。
            </Text>
          </div>
          <Space>
            {canVisitWorkflowModels && (
              <Button onClick={() => navigate('/workflow/models')}>BPMN 流程图</Button>
            )}
            <Select<LeaveRequestStatus>
              allowClear
              placeholder="按状态筛选"
              style={{ width: 150 }}
              value={statusFilter}
              onChange={(val) => {
                setStatusFilter(val)
                setPage(1)
              }}
              options={Object.entries(STATUS_META).map(([value, meta]) => ({
                value,
                label: meta.label,
              }))}
            />
            {hasOperation('approval:submit') && (
              <Button type="primary" onClick={() => setDrawerOpen(true)}>
                发起请假
              </Button>
            )}
          </Space>
        </div>
      </Card>

      <Card>
        <Table<LeaveRequestItem>
          rowKey="id"
          loading={loading}
          columns={columns}
          dataSource={items}
          pagination={{
            current: page,
            pageSize: 20,
            total,
            onChange: (next) => setPage(next),
          }}
        />
      </Card>

      <Drawer
        title="发起请假申请"
        open={drawerOpen}
        width={480}
        onClose={() => setDrawerOpen(false)}
        destroyOnClose
      >
        <Form<SubmitFormValues>
          form={form}
          layout="vertical"
          initialValues={{ leaveType: 'ANNUAL' }}
          onFinish={(values) => {
            void handleSubmit(values)
          }}
        >
          <Form.Item
            label="请假类型"
            name="leaveType"
            rules={[{ required: true, message: '请选择请假类型' }]}
          >
            <Select
              options={Object.entries(LEAVE_TYPE_LABELS).map(([value, label]) => ({
                value,
                label,
              }))}
            />
          </Form.Item>

          <Form.Item
            label="请假日期（起止日期）"
            name="dateRange"
            rules={[{ required: true, message: '请选择起止日期' }]}
          >
            <RangePicker style={{ width: '100%' }} />
          </Form.Item>

          <Alert
            type={workingDaysPreview > 0 ? 'info' : 'warning'}
            showIcon
            className="mb-4"
            message={`折算请假天数：${workingDaysPreview} 个工作日（周一至周五，自动排除周末）`}
          />

          <Form.Item
            label="请假事由"
            name="reason"
            rules={[
              { required: true, message: '请填写请假事由' },
              { max: 512, message: '事由不能超过 512 个字符' },
            ]}
          >
            <Input.TextArea rows={4} placeholder="请填写请假原因" maxLength={512} showCount />
          </Form.Item>

          <Form.Item>
            <Space>
              <Button type="primary" htmlType="submit" loading={submitting}>
                提交申请
              </Button>
              <Button onClick={() => setDrawerOpen(false)}>取消</Button>
            </Space>
          </Form.Item>
        </Form>
      </Drawer>

      <Drawer
        title="请假审批 BPMN 流程图"
        open={Boolean(flowRecord)}
        width={820}
        onClose={() => setFlowRecord(null)}
        extra={
          <Space>
            {flowRecord?.status === 'PENDING_APPROVAL' &&
            Boolean(currentUserId) &&
            String(flowRecord.applicantUserId) === String(currentUserId) ? (
              <Button type="primary" onClick={() => handleUrge(flowRecord)}>
                {urgedIds[flowRecord.id] ? `已催办(${urgedIds[flowRecord.id]})` : '催办当前节点'}
              </Button>
            ) : null}
            {canVisitWorkflowModels && (
              <Button type="link" onClick={() => navigate('/workflow/models')}>
                打开 BPMN 模型设计器
              </Button>
            )}
          </Space>
        }
      >
        {flowRecord ? (
          <div className="space-y-4">
            <Descriptions bordered size="small" column={2}>
              <Descriptions.Item label="业务单号" span={2}>
                {flowRecord.id}
              </Descriptions.Item>
              <Descriptions.Item label="请假类型">
                {LEAVE_TYPE_LABELS[flowRecord.leaveType] ?? flowRecord.leaveType}
              </Descriptions.Item>
              <Descriptions.Item label="工作日天数">
                <Tag color="blue">{flowRecord.workingDays} 工作日</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="起止日期" span={2}>
                {flowRecord.startDate} ~ {flowRecord.endDate}
              </Descriptions.Item>
              <Descriptions.Item label="请假事由" span={2}>
                {flowRecord.reason}
              </Descriptions.Item>
              <Descriptions.Item label="当前状态" span={2}>
                <Tag color={STATUS_META[flowRecord.status]?.color ?? 'default'}>
                  {STATUS_META[flowRecord.status]?.label ?? flowRecord.status}
                </Tag>
              </Descriptions.Item>
            </Descriptions>

            <LeaveApprovalFlowPanel
              record={flowRecord}
              isSelf={Boolean(currentUserId) && String(flowRecord.applicantUserId) === String(currentUserId)}
              urgedAt={urgedIds[flowRecord.id]}
              onUrge={handleUrge}
              onApprove={hasOperation('approval:approve') ? (r) => handleDecide(r, 'APPROVED') : undefined}
              onReject={hasOperation('approval:reject') ? (r) => handleDecide(r, 'REJECTED') : undefined}
            />
          </div>
        ) : null}
      </Drawer>
    </div>
  )
}
