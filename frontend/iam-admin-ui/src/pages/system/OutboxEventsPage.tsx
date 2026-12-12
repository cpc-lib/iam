import { useCallback, useEffect, useState } from 'react'
import { ReloadOutlined } from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Segmented,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { ApiError, resolveErrorMessage } from '@/api/client/errors'
import {
  OUTBOX_SOURCES,
  discardOutboxEvent,
  grantOutboxReplayBudget,
  queryDeadOutboxEvents,
  replayDeadOutboxEvent,
  type DeadOutboxEvent,
  type OutboxEventSource,
} from '@/api/system/outbox'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { dayjs } from '@/utils/dayjs'

function formatTime(value?: string | null): string {
  if (!value) return '—'
  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format('YYYY-MM-DD HH:mm:ss') : '—'
}

interface GrantFormValues {
  grantedReplays: number
  reason: string
}

export default function OutboxEventsPage() {
  const { message, modal } = App.useApp()
  const { hasOperation } = usePageSchema('outbox-events')

  const [source, setSource] = useState<OutboxEventSource>(OUTBOX_SOURCES[0].key)
  const [rows, setRows] = useState<DeadOutboxEvent[]>([])
  const [loading, setLoading] = useState(false)
  const [degraded, setDegraded] = useState(false)
  const [actingId, setActingId] = useState<string | null>(null)
  const [grantTarget, setGrantTarget] = useState<DeadOutboxEvent | null>(null)
  const [granting, setGranting] = useState(false)
  const [grantForm] = Form.useForm<GrantFormValues>()
  const [discardTarget, setDiscardTarget] = useState<DeadOutboxEvent | null>(null)
  const [discarding, setDiscarding] = useState(false)
  const [discardForm] = Form.useForm<{ reason: string }>()

  const activeSource =
    OUTBOX_SOURCES.find((item) => item.key === source) ?? OUTBOX_SOURCES[0]

  const load = useCallback(
    async (current: OutboxEventSource): Promise<void> => {
      setLoading(true)
      try {
        setRows(await queryDeadOutboxEvents(current))
        setDegraded(false)
      } catch (error) {
        if (error instanceof ApiError && (error.status === 404 || error.status === 503)) {
          setDegraded(true)
          setRows([])
        } else {
          message.error(resolveErrorMessage(error))
        }
      } finally {
        setLoading(false)
      }
    },
    [message],
  )

  useEffect(() => {
    void load(source)
  }, [load, source])

  const replay = (row: DeadOutboxEvent): void => {
    modal.confirm({
      title: '确认重投该 Outbox 事件？',
      content:
        '事件将从 DEAD 置回 PENDING 并把失败次数清零，由 Outbox relay 重新投递到原始交换机与路由键；消费方需保证幂等。若根因未修复，事件会再次进入 DEAD 并消耗一次人工重投预算。',
      okText: '重投',
      cancelText: '取消',
      onOk: async () => {
        setActingId(row.id)
        try {
          await replayDeadOutboxEvent(source, row.id)
          message.success('事件已重新进入投递队列')
          await load(source)
        } catch (error) {
          if (error instanceof ApiError && error.status === 409) {
            message.error(
              '重投被拒绝：事件正在投递/已发布，或人工重投次数已达上限。根因已修可追加额度；确认无法修复则改用「放弃」并做业务补偿。',
            )
          } else {
            message.error(resolveErrorMessage(error))
          }
        } finally {
          setActingId(null)
        }
      },
    })
  }

  const submitGrant = async (): Promise<void> => {
    if (!grantTarget) return
    let values: GrantFormValues
    try {
      values = await grantForm.validateFields()
    } catch {
      return
    }
    setGranting(true)
    try {
      await grantOutboxReplayBudget(source, grantTarget.id, values)
      message.success('已追加人工重投额度，请尽快重投并观察事件是否再次失败')
      setGrantTarget(null)
      grantForm.resetFields()
      await load(source)
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        message.error(
          '追加被拒绝：事件已不在 DEAD 状态，或该事件的累计追加额度已达服务端上限。请确认根因已修复。',
        )
      } else {
        message.error(resolveErrorMessage(error))
      }
    } finally {
      setGranting(false)
    }
  }

  const submitDiscard = async (): Promise<void> => {
    if (!discardTarget) return
    let values: { reason: string }
    try {
      values = await discardForm.validateFields()
    } catch {
      return
    }
    setDiscarding(true)
    try {
      await discardOutboxEvent(source, discardTarget.id, values)
      message.success('事件已置为 DISCARDED（保留审计记录），请同步完成业务侧数据补偿')
      setDiscardTarget(null)
      discardForm.resetFields()
      await load(source)
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        message.error('放弃被拒绝：事件已不在 DEAD 状态，请刷新后再确认。')
      } else {
        message.error(resolveErrorMessage(error))
      }
    } finally {
      setDiscarding(false)
    }
  }

  const columns: ColumnsType<DeadOutboxEvent> = [
    {
      title: 'Outbox ID',
      dataIndex: 'id',
      width: 200,
      render: (id: string) => (
        <Typography.Text copyable={{ text: id }} className="text-xs">
          {id}
        </Typography.Text>
      ),
    },
    {
      title: '事件类型',
      dataIndex: 'eventType',
      width: 230,
      render: (value: string) => <Tag color="blue">{value}</Tag>,
    },
    { title: '聚合类型', dataIndex: 'aggregateType', width: 130 },
    { title: '聚合 ID', dataIndex: 'aggregateId', width: 180, ellipsis: true },
    { title: '聚合版本', dataIndex: 'aggregateVersion', width: 100 },
    {
      title: '失败原因',
      dataIndex: 'lastErrorCode',
      width: 200,
      ellipsis: true,
      render: (value: string | null) => (value ? <Tag color="orange">{value}</Tag> : '—'),
    },
    {
      title: 'relay 重试',
      dataIndex: 'retryCount',
      width: 100,
    },
    {
      title: '人工重投',
      dataIndex: 'manualReplayCount',
      width: 170,
      render: (value: number, row) => (
        <Space size={4} wrap>
          <Tag color={value > 0 ? 'orange' : 'default'}>{value} 次</Tag>
          {row.manualReplayBudget > 0 && (
            <Tag color="purple">额外 +{row.manualReplayBudget}</Tag>
          )}
        </Space>
      ),
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      width: 180,
      render: (value: string) => formatTime(value),
    },
    {
      title: '操作',
      key: 'actions',
      width: 190,
      fixed: 'right',
      render: (_, row) => {
        const canReplay = hasOperation('outbox-event:replay')
        const canGrant = hasOperation('outbox-event:grant-budget')
        const canDiscard = hasOperation('outbox-event:discard')
        if (!canReplay && !canGrant && !canDiscard) {
          return <span className="text-xs text-slate-400">无权限</span>
        }
        return (
          <Space size={0} wrap>
            {canReplay && (
              <Button
                size="small"
                type="link"
                disabled={actingId === row.id}
                onClick={() => replay(row)}
              >
                重投
              </Button>
            )}
            {canGrant && (
              <Button
                size="small"
                type="link"
                onClick={() => {
                  grantForm.setFieldsValue({ grantedReplays: 1, reason: '' })
                  setGrantTarget(row)
                }}
              >
                追加额度
              </Button>
            )}
            {canDiscard && (
              <Button
                size="small"
                type="link"
                danger
                onClick={() => {
                  discardForm.setFieldsValue({ reason: '' })
                  setDiscardTarget(row)
                }}
              >
                放弃
              </Button>
            )}
          </Space>
        )
      },
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold text-slate-800">Outbox 死信重投</h1>
          <p className="mt-1 text-sm text-slate-400">
            业务事务写入 Outbox 但投递重试耗尽后事件会停在 DEAD，在此确认根因后人工重投
          </p>
        </div>
        <Button icon={<ReloadOutlined />} loading={loading} onClick={() => void load(source)}>
          刷新
        </Button>
      </div>

      <Alert
        type="info"
        showIcon
        message="人工介入原则"
        description="只有 DEAD 事件可重投：PENDING/CLAIMED 由 relay 持有，强制重发会与其租约抢同一行。人工重投有预算上限（默认每条事件 3 次）；根因已修可追加额度（有单次与累计上限）；追加到顶仍失败说明无法靠重投修复，应「放弃」该事件并在业务侧补偿数据。"
      />

      {degraded && (
        <Alert
          type="warning"
          showIcon
          message="该服务的 Outbox 台账不可用"
          description="接口返回 503/404：可能该服务未启用数据源/Outbox 组件，或网关未放行管理端路由。请检查服务状态后重试。"
        />
      )}

      <Card className="rounded-2xl">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <Segmented<OutboxEventSource>
            value={source}
            onChange={(value) => setSource(value)}
            options={OUTBOX_SOURCES.map((item) => ({ value: item.key, label: item.label }))}
          />
          <span className="text-xs text-slate-400">{activeSource.description}</span>
        </div>

        <Table<DeadOutboxEvent>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={rows}
          loading={loading}
          scroll={{ x: 1500 }}
          pagination={{
            defaultPageSize: 10,
            showSizeChanger: true,
            showTotal: (total) => `共 ${total} 条 DEAD 事件`,
          }}
          locale={{
            emptyText: (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={degraded ? 'Outbox 台账不可用' : '当前没有投递失败的事件'}
              >
                <Space>
                  <Button icon={<ReloadOutlined />} onClick={() => void load(source)}>
                    重新查询
                  </Button>
                </Space>
              </Empty>
            ),
          }}
        />
      </Card>

      <Modal
        open={grantTarget !== null}
        title="追加人工重投额度"
        okText="确认追加"
        cancelText="取消"
        confirmLoading={granting}
        onOk={() => void submitGrant()}
        onCancel={() => {
          setGrantTarget(null)
          grantForm.resetFields()
        }}
      >
        <Alert
          type="warning"
          showIcon
          className="mb-4"
          message="仅在根因已修复、但重投预算耗尽时使用"
          description="追加额度不会清零已有的重投次数（保留审计），也不会自动重投。追加后仍需手动重投并观察事件是否再次失败。"
        />
        <Form form={grantForm} layout="vertical" preserve={false}>
          <Form.Item
            name="grantedReplays"
            label="追加次数"
            rules={[{ required: true, message: '请输入追加次数' }]}
          >
            <InputNumber min={1} max={5} precision={0} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item
            name="reason"
            label="追加原因（必填，会记入服务日志）"
            rules={[
              { required: true, message: '请填写追加原因' },
              { max: 200, message: '追加原因不能超过 200 字符' },
            ]}
          >
            <Input.TextArea rows={3} maxLength={200} showCount />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        open={discardTarget !== null}
        title="放弃该死信事件"
        okText="确认放弃"
        okButtonProps={{ danger: true }}
        cancelText="取消"
        confirmLoading={discarding}
        onOk={() => void submitDiscard()}
        onCancel={() => {
          setDiscardTarget(null)
          discardForm.resetFields()
        }}
      >
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="这是最后手段：放弃后事件不会再被投递"
          description="仅在追加额度到顶仍反复失败、且确认无法通过重投修复时使用。记录不会被删除（保留 payload 与失败原因供审计），但你必须在业务侧完成数据补偿（对账/补数），否则业务事实会永久缺失。"
        />
        <Form form={discardForm} layout="vertical" preserve={false}>
          <Form.Item
            name="reason"
            label="放弃原因与补偿方式（必填，会记入服务日志）"
            rules={[
              { required: true, message: '请填写放弃原因与已完成的补偿方式' },
              { max: 200, message: '不能超过 200 字符' },
            ]}
          >
            <Input.TextArea rows={3} maxLength={200} showCount />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
