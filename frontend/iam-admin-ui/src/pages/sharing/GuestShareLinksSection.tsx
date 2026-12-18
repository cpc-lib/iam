import { LinkOutlined, PlusOutlined, ReloadOutlined, StopOutlined } from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  DatePicker,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
} from 'antd'
import type { TableColumnsType } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { resolveErrorMessage } from '@/api/client/errors'
import {
  createGuestShareLink,
  listGuestShareLinks,
  revokeGuestShareLink,
  type GuestShareLinkItem,
} from '@/api/sharing/guestLinks'

const STATUS_COLORS: Record<string, string> = {
  ACTIVE: 'green',
  REVOKED: 'default',
  EXPIRED: 'orange',
  EXHAUSTED: 'red',
}

export function GuestShareLinksSection() {
  const { message } = App.useApp()
  const [items, setItems] = useState<GuestShareLinkItem[]>([])
  const [loading, setLoading] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [createdToken, setCreatedToken] = useState<string | null>(null)
  const [form] = Form.useForm()

  const loadLinks = useCallback(async () => {
    setLoading(true)
    try {
      const list = await listGuestShareLinks(100)
      setItems(list)
    } catch (err) {
      message.error(resolveErrorMessage(err))
    } finally {
      setLoading(false)
    }
  }, [message])

  useEffect(() => {
    void loadLinks()
  }, [loadLinks])

  const handleCreate = async () => {
    try {
      const values = await form.validateFields()
      setSubmitting(true)
      const res = await createGuestShareLink({
        resourceType: values.resourceType,
        resourceId: String(values.resourceId).trim(),
        resourceName: values.resourceName || undefined,
        passcode: values.passcode || undefined,
        maxAccessCount: values.maxAccessCount ?? 10,
        watermarkEnforced: values.watermarkEnforced ?? true,
        expiresAt: values.expiresAt ? values.expiresAt.toISOString() : undefined,
      })
      setCreatedToken(res.shareToken)
      setCreateOpen(false)
      form.resetFields()
      message.success('外部访客受控分享链接已生成')
      void loadLinks()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  const handleRevoke = async (linkId: string) => {
    try {
      await revokeGuestShareLink(linkId)
      message.success('外部访客链接已撤销')
      void loadLinks()
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const columns: TableColumnsType<GuestShareLinkItem> = [
    { title: '链接 ID', dataIndex: 'id', width: 170, ellipsis: true },
    {
      title: '目标资源',
      key: 'resource',
      render: (_, r) => (
        <Space size={4}>
          <Tag>{r.resourceType}</Tag>
          <span>{r.resourceName || r.resourceId}</span>
        </Space>
      ),
    },
    {
      title: '访问次数',
      key: 'quota',
      width: 110,
      render: (_, r) => `${r.accessCount} / ${r.maxAccessCount}`,
    },
    {
      title: '安全约束',
      key: 'security',
      width: 180,
      render: (_, r) => (
        <Space size={4}>
          {r.passcodeRequired && <Tag color="purple">提取码</Tag>}
          {r.watermarkEnforced && <Tag color="blue">强制水印</Tag>}
        </Space>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (status: string) => <Tag color={STATUS_COLORS[status] ?? 'default'}>{status}</Tag>,
    },
    { title: '过期时间', dataIndex: 'expiresAt', width: 190, ellipsis: true },
    {
      title: '操作',
      key: 'action',
      width: 100,
      render: (_, r) =>
        r.status === 'ACTIVE' ? (
          <Popconfirm title="确认立即撤销该外部访客链接？" onConfirm={() => handleRevoke(r.id)}>
            <Button type="link" danger size="small" icon={<StopOutlined />}>
              撤销
            </Button>
          </Popconfirm>
        ) : (
          <Typography.Text type="secondary">-</Typography.Text>
        ),
    },
  ]

  return (
    <Card
      title={
        <Space>
          <LinkOutlined />
          <span>受控外部访客分享链接（限时 / 限次 / 提取码 / 强制水印）</span>
        </Space>
      }
      extra={
        <Space>
          <Button icon={<ReloadOutlined />} onClick={() => void loadLinks()}>
            刷新
          </Button>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreateOpen(true)}>
            创建访客链接
          </Button>
        </Space>
      }
      style={{ marginTop: 16 }}
    >
      <Table<GuestShareLinkItem>
        rowKey="id"
        size="small"
        loading={loading}
        dataSource={items}
        columns={columns}
        pagination={{ pageSize: 10 }}
      />

      <Modal
        title="创建受控外部访客分享链接"
        open={createOpen}
        confirmLoading={submitting}
        onOk={handleCreate}
        onCancel={() => setCreateOpen(false)}
        destroyOnClose
      >
        <Form
          form={form}
          layout="vertical"
          initialValues={{ resourceType: 'FILE', maxAccessCount: 10, watermarkEnforced: true }}
        >
          <Form.Item name="resourceType" label="资源类型" rules={[{ required: true }]}>
            <Select
              options={[
                { label: '文件 (FILE)', value: 'FILE' },
                { label: '文档 (DOCUMENT)', value: 'DOCUMENT' },
                { label: '目录 (FOLDER)', value: 'FOLDER' },
              ]}
            />
          </Form.Item>
          <Form.Item name="resourceId" label="资源 ID" rules={[{ required: true, message: '请输入正整数资源 ID' }]}>
            <Input placeholder="例如：88001" />
          </Form.Item>
          <Form.Item name="resourceName" label="资源展示名称（可选）">
            <Input placeholder="例如：合作协议草案.pdf" />
          </Form.Item>
          <Form.Item name="passcode" label="提取码（可选，4-32 位，服务端仅存 SHA-256 哈希）">
            <Input.Password placeholder="留空表示免提取码" />
          </Form.Item>
          <Form.Item name="maxAccessCount" label="最大访问次数" rules={[{ required: true }]}>
            <InputNumber min={1} max={10000} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="expiresAt" label="过期时间（默认 7 天，最长 90 天）">
            <DatePicker showTime style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="watermarkEnforced" label="强制动态水印（Fail-Closed 默认开启）" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="访客分享令牌（仅展示一次，请立即复制）"
        open={Boolean(createdToken)}
        onOk={() => setCreatedToken(null)}
        onCancel={() => setCreatedToken(null)}
        cancelButtonProps={{ style: { display: 'none' } }}
      >
        <Alert
          type="warning"
          showIcon
          message="服务端仅保存该令牌的 SHA-256 哈希，关闭弹窗后无法再次查看明文。"
          style={{ marginBottom: 12 }}
        />
        <Typography.Paragraph copyable code>
          {createdToken}
        </Typography.Paragraph>
      </Modal>
    </Card>
  )
}
