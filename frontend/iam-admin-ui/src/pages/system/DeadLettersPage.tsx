import { useCallback, useEffect, useState } from 'react'
import { AlertOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import {
  App,
  Alert,
  Button,
  Card,
  Descriptions,
  Drawer,
  Empty,
  Form,
  Input,
  Radio,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { ApiError, resolveErrorMessage } from '@/api/client/errors'
import {
  discardDeadLetter,
  discardPlatformDeadLetter,
  fetchDeadLetterDetail,
  fetchPlatformDeadLetterDetail,
  queryDeadLetters,
  queryPlatformDeadLetters,
  replayDeadLetter,
  replayPlatformDeadLetter,
} from '@/api/audit'
import { usePageSchema } from '@/hooks/useServerMetadata'
import { dayjs } from '@/utils/dayjs'
import type { DeadLetterDetail, DeadLetterStatus, DeadLetterSummary } from '@/types/audit'

/** DEF-180：死信作用域。平台作用域固定查询 tenant=0 的平台死信（DEF-163）。 */
type DeadLetterScope = 'tenant' | 'platform'

interface DeadLetterQueryValues {
  status?: DeadLetterStatus
  queueName?: string
  limit?: number
}

const STATUS_META: Record<DeadLetterStatus, { text: string; color: string }> = {
  PENDING: { text: '待处置', color: 'orange' },
  REPLAYED: { text: '已重投', color: 'green' },
  DISCARDED: { text: '已丢弃', color: 'default' },
}

function formatTime(value?: string | null): string {
  if (!value) return '—'
  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format('YYYY-MM-DD HH:mm:ss') : '—'
}

function prettyJson(raw?: string | null): string {
  if (!raw) return '—'
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

export default function DeadLettersPage() {
  const { message, modal } = App.useApp()
  const { hasOperation } = usePageSchema('mq-dead-letters')
  const [form] = Form.useForm<DeadLetterQueryValues>()

  const platformAllowed = hasOperation('mq-dead-letter:platform-read')
  const [scope, setScope] = useState<DeadLetterScope>('tenant')
  const [rows, setRows] = useState<DeadLetterSummary[]>([])
  const [loading, setLoading] = useState(false)
  const [degraded, setDegraded] = useState(false)
  const [actingId, setActingId] = useState<string | null>(null)
  const [detail, setDetail] = useState<DeadLetterDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)

  const load = useCallback(
    async (values: DeadLetterQueryValues): Promise<void> => {
      setLoading(true)
      try {
        const params = {
          status: values.status,
          queueName: values.queueName?.trim() || undefined,
          limit: values.limit ?? 50,
        }
        const data =
          scope === 'platform' ? await queryPlatformDeadLetters(params) : await queryDeadLetters(params)
        setRows(data)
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
    [message, scope],
  )

  useEffect(() => {
    form.submit()
  }, [form, scope])

  const refresh = useCallback(() => {
    form.submit()
  }, [form])

  const openDetail = async (row: DeadLetterSummary): Promise<void> => {
    setDetailLoading(true)
    try {
      setDetail(
        scope === 'platform'
          ? await fetchPlatformDeadLetterDetail(row.id)
          : await fetchDeadLetterDetail(row.id),
      )
    } catch (error) {
      message.error(resolveErrorMessage(error))
    } finally {
      setDetailLoading(false)
    }
  }

  const decide = (row: DeadLetterSummary, action: 'replay' | 'discard'): void => {
    const isReplay = action === 'replay'
    const isPlatform = scope === 'platform'
    modal.confirm({
      title: isReplay ? '确认重投该死信消息？' : '确认丢弃该死信消息？',
      content: isReplay
        ? `将按原始交换机和路由键重新投递到「${row.originalQueue ?? row.queueName}」，消费者需具备幂等处理能力。${isPlatform ? '当前为平台作用域（tenant=0），请确认影响面。' : ''}`
        : '丢弃后该消息不再重投，处置留痕将保留在死信台账中。',
      okText: isReplay ? '重投' : '丢弃',
      okButtonProps: { danger: !isReplay },
      cancelText: '取消',
      onOk: async () => {
        setActingId(row.id)
        try {
          if (isReplay) {
            if (isPlatform) {
              await replayPlatformDeadLetter(row.id)
            } else {
              await replayDeadLetter(row.id)
            }
            message.success('死信消息已重投')
          } else {
            if (isPlatform) {
              await discardPlatformDeadLetter(row.id)
            } else {
              await discardDeadLetter(row.id)
            }
            message.success('死信消息已丢弃')
          }
          refresh()
        } catch (error) {
          message.error(resolveErrorMessage(error))
        } finally {
          setActingId(null)
        }
      },
    })
  }

  const canReplay =
    scope === 'platform' ? hasOperation('mq-dead-letter:platform-replay') : hasOperation('mq-dead-letter:replay')
  const canDiscard =
    scope === 'platform' ? hasOperation('mq-dead-letter:platform-discard') : hasOperation('mq-dead-letter:discard')

  const columns: ColumnsType<DeadLetterSummary> = [
    {
      title: '死信 ID',
      dataIndex: 'id',
      width: 200,
      render: (id: string) => (
        <Typography.Text copyable={{ text: id }} className="text-xs">
          {id}
        </Typography.Text>
      ),
    },
    {
      title: '死信队列',
      dataIndex: 'queueName',
      width: 220,
      ellipsis: true,
    },
    {
      title: '原始队列',
      dataIndex: 'originalQueue',
      width: 200,
      ellipsis: true,
      render: (value: string | null) => value ?? '—',
    },
    {
      title: '路由键',
      dataIndex: 'routingKey',
      width: 200,
      ellipsis: true,
      render: (value: string | null) => (value ? <Tag color="blue">{value}</Tag> : '—'),
    },
    {
      title: '失败原因',
      dataIndex: 'errorCode',
      width: 180,
      ellipsis: true,
      render: (value: string | null) => value ?? '—',
    },
    {
      title: '重投次数',
      dataIndex: 'replayCount',
      width: 100,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
      render: (status: DeadLetterStatus) => (
        <Tag color={STATUS_META[status].color}>{STATUS_META[status].text}</Tag>
      ),
    },
    {
      title: '首次进入',
      dataIndex: 'firstSeenAt',
      width: 180,
      render: (value: string) => formatTime(value),
    },
    {
      title: '操作',
      key: 'actions',
      width: 210,
      fixed: 'right',
      render: (_, row) => (
        <Space size="small">
          <Button size="small" type="link" onClick={() => void openDetail(row)}>
            详情
          </Button>
          {canReplay && (
            <Button
              size="small"
              type="link"
              disabled={row.status !== 'PENDING' || actingId === row.id}
              onClick={() => decide(row, 'replay')}
            >
              重投
            </Button>
          )}
          {canDiscard && (
            <Button
              size="small"
              type="link"
              danger
              disabled={row.status !== 'PENDING' || actingId === row.id}
              onClick={() => decide(row, 'discard')}
            >
              丢弃
            </Button>
          )}
        </Space>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold text-slate-800">MQ 死信管理</h1>
          <p className="mt-1 text-sm text-slate-400">
            死信消息落库留痕、按原始路由重投或人工丢弃，避免消息静默丢失
          </p>
        </div>
        <Button icon={<ReloadOutlined />} onClick={refresh} loading={loading}>
          刷新
        </Button>
      </div>

      <Alert
        type="info"
        showIcon
        icon={<AlertOutlined />}
        message="人工介入原则"
        description="死信消息先落库为可审计台账，再由运维人员决定重投或丢弃；重投走原始交换机与路由键，消费者需保证幂等。租户与操作人一律取自网关委托上下文。"
      />

      {platformAllowed && (
        <Card className="rounded-2xl !py-2">
          <Radio.Group
            value={scope}
            onChange={(event) => setScope(event.target.value as DeadLetterScope)}
            optionType="button"
            buttonStyle="solid"
            options={[
              { value: 'tenant', label: '本租户死信' },
              { value: 'platform', label: '平台作用域（tenant=0）' },
            ]}
          />
          <span className="ml-3 text-xs text-slate-400">
            {scope === 'platform'
              ? '平台作用域固定查询/处置 tenant=0 的平台死信，需 platform-read / platform-replay / platform-discard 权限。'
              : '本租户作用域按网关委托上下文的租户隔离查询。'}
          </span>
        </Card>
      )}

      {degraded && (
        <Alert
          type="warning"
          showIcon
          message="死信台账不可用"
          description="死信查询接口（/admin/v1/audit/dead-letters）无法访问：可能后端未启动、iam.audit.enabled=false 或死信台账未启用。请检查服务状态后重试。"
        />
      )}

      <Card className="rounded-2xl">
        <Form<DeadLetterQueryValues>
          form={form}
          layout="inline"
          onFinish={(values) => void load(values)}
          initialValues={{ limit: 50 }}
          className="mb-5 flex flex-wrap items-center gap-3"
        >
          <Form.Item name="status" label="处置状态" className="mb-0">
            <Select
              allowClear
              style={{ width: 150 }}
              placeholder="全部状态"
              options={[
                { value: 'PENDING', label: '待处置' },
                { value: 'REPLAYED', label: '已重投' },
                { value: 'DISCARDED', label: '已丢弃' },
              ]}
            />
          </Form.Item>
          <Form.Item name="queueName" label="死信队列" className="mb-0">
            <Input allowClear style={{ width: 260 }} placeholder="精确匹配，如 iam.audit.auth-login.dlq" />
          </Form.Item>
          <Form.Item className="mb-0">
            <Space>
              <Button type="primary" htmlType="submit" icon={<SearchOutlined />} loading={loading}>
                查询
              </Button>
              <Button
                onClick={() => {
                  form.resetFields()
                  form.submit()
                }}
              >
                重置
              </Button>
            </Space>
          </Form.Item>
        </Form>

        <Table<DeadLetterSummary>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={rows}
          loading={loading}
          scroll={{ x: 1600 }}
          pagination={{
            defaultPageSize: 10,
            pageSizeOptions: ['10', '20', '50', '100'],
            showSizeChanger: true,
            showTotal: (total) => `共 ${total} 条死信记录`,
          }}
          locale={{
            emptyText: (
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={degraded ? '死信台账不可用，暂无数据' : '当前没有死信消息'}
              >
                <Button icon={<ReloadOutlined />} onClick={refresh}>
                  重新查询
                </Button>
              </Empty>
            ),
          }}
        />
      </Card>

      <Drawer
        title="死信详情"
        width={720}
        open={detail !== null}
        loading={detailLoading}
        onClose={() => setDetail(null)}
      >
        {detail && (
          <div className="space-y-4">
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="死信 ID">{detail.id}</Descriptions.Item>
              <Descriptions.Item label="死信队列">{detail.queueName}</Descriptions.Item>
              <Descriptions.Item label="原始队列">{detail.originalQueue ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="原始交换机">
                {detail.originalExchange ?? '—'}
              </Descriptions.Item>
              <Descriptions.Item label="路由键">{detail.routingKey ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="事件类型">{detail.eventType ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="失败原因">
                {detail.errorCode ?? '—'}
                {detail.errorMessage ? `：${detail.errorMessage}` : ''}
              </Descriptions.Item>
              <Descriptions.Item label="处置状态">
                <Tag color={STATUS_META[detail.status].color}>{STATUS_META[detail.status].text}</Tag>
              </Descriptions.Item>
              <Descriptions.Item label="重投次数">{detail.replayCount}</Descriptions.Item>
              <Descriptions.Item label="首次进入">{formatTime(detail.firstSeenAt)}</Descriptions.Item>
              <Descriptions.Item label="处置时间">{formatTime(detail.resolvedAt)}</Descriptions.Item>
              <Descriptions.Item label="处置人">{detail.resolvedBy ?? '—'}</Descriptions.Item>
              <Descriptions.Item label="处置备注">{detail.resolutionNote ?? '—'}</Descriptions.Item>
            </Descriptions>
            <div>
              <div className="mb-2 text-sm font-medium text-slate-600">原始消息体</div>
              <pre className="max-h-64 overflow-auto rounded-lg bg-slate-50 p-3 text-xs leading-5 text-slate-600">
                {prettyJson(detail.payload)}
              </pre>
            </div>
            <div>
              <div className="mb-2 text-sm font-medium text-slate-600">可重投消息头</div>
              <pre className="max-h-64 overflow-auto rounded-lg bg-slate-50 p-3 text-xs leading-5 text-slate-600">
                {prettyJson(detail.headersJson)}
              </pre>
            </div>
          </div>
        )}
      </Drawer>
    </div>
  )
}
