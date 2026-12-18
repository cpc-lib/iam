import { BellOutlined, CheckOutlined, ReloadOutlined } from '@ant-design/icons'
import {
  App,
  Badge,
  Button,
  Drawer,
  Empty,
  Form,
  Input,
  List,
  Select,
  Space,
  Switch,
  Tabs,
  Tag,
  Typography,
} from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { resolveErrorMessage } from '@/api/client/errors'
import {
  getUnreadNotificationCount,
  listMyNotifications,
  listNotificationChannels,
  markAllNotificationsRead,
  markNotificationRead,
  upsertNotificationChannel,
  type NotificationChannelConfig,
  type NotificationItem,
} from '@/api/system/notifications'

const SEVERITY_COLORS: Record<string, string> = {
  CRITICAL: 'red',
  WARNING: 'orange',
  INFO: 'blue',
}

export function NotificationCenterButton() {
  const { message } = App.useApp()
  const [open, setOpen] = useState(false)
  const [unreadCount, setUnreadCount] = useState(0)
  const [items, setItems] = useState<NotificationItem[]>([])
  const [nextCursor, setNextCursor] = useState<string | null>(null)
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(false)
  const [channels, setChannels] = useState<NotificationChannelConfig[]>([])
  const [channelForm] = Form.useForm()

  const refreshUnread = useCallback(async () => {
    try {
      const res = await getUnreadNotificationCount()
      setUnreadCount(res.unreadCount ?? 0)
    } catch {
      // Silently ignore badge polling failure when offline or unauthenticated
    }
  }, [])

  const loadInbox = useCallback(
    async (cursor?: string | null, append = false) => {
      setLoading(true)
      try {
        const page = await listMyNotifications({ cursor, limit: 20 })
        setItems((prev) => (append ? [...prev, ...page.items] : page.items))
        setNextCursor(page.nextCursor)
        setHasMore(page.hasMore)
      } catch (err) {
        message.error(resolveErrorMessage(err))
      } finally {
        setLoading(false)
      }
    },
    [message],
  )

  const loadChannels = useCallback(async () => {
    try {
      const list = await listNotificationChannels()
      setChannels(list)
    } catch {
      // Non-admin users may not have tenant:read; keep empty gracefully
      setChannels([])
    }
  }, [])

  useEffect(() => {
    refreshUnread()
  }, [refreshUnread])

  const handleOpen = () => {
    setOpen(true)
    loadInbox(null, false)
    loadChannels()
    refreshUnread()
  }

  const handleMarkRead = async (id: string) => {
    try {
      await markNotificationRead(id)
      setItems((prev) => prev.map((it) => (it.id === id ? { ...it, read: true } : it)))
      setUnreadCount((c) => Math.max(0, c - 1))
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const handleMarkAllRead = async () => {
    try {
      await markAllNotificationsRead()
      setItems((prev) => prev.map((it) => ({ ...it, read: true })))
      setUnreadCount(0)
      message.success('已全部标为已读')
    } catch (err) {
      message.error(resolveErrorMessage(err))
    }
  }

  const handleSaveChannel = async () => {
    try {
      const values = await channelForm.validateFields()
      await upsertNotificationChannel(values.channelType, {
        channelName: values.channelName,
        endpointUrl: values.endpointUrl || undefined,
        enabled: Boolean(values.enabled),
        quietHoursStart: values.quietHoursStart || undefined,
        quietHoursEnd: values.quietHoursEnd || undefined,
      })
      message.success('通知渠道配置已保存')
      channelForm.resetFields()
      loadChannels()
    } catch (err) {
      if (err && typeof err === 'object' && 'errorFields' in err) return
      message.error(resolveErrorMessage(err))
    }
  }

  return (
    <>
      <Badge count={unreadCount} size="small" overflowCount={99}>
        <Button
          type="text"
          icon={<BellOutlined />}
          onClick={handleOpen}
          aria-label="消息通知中心"
        />
      </Badge>

      <Drawer
        title="统一消息通知中心"
        open={open}
        onClose={() => setOpen(false)}
        width={520}
        extra={
          <Space>
            <Button size="small" icon={<ReloadOutlined />} onClick={() => loadInbox(null, false)}>
              刷新
            </Button>
            <Button size="small" icon={<CheckOutlined />} onClick={handleMarkAllRead} disabled={unreadCount === 0}>
              全部已读
            </Button>
          </Space>
        }
      >
        <Tabs
          items={[
            {
              key: 'inbox',
              label: `站内信 (${unreadCount})`,
              children: (
                <div>
                  {items.length === 0 && !loading ? (
                    <Empty description="暂无通知消息" />
                  ) : (
                    <List
                      loading={loading}
                      dataSource={items}
                      renderItem={(item) => (
                        <List.Item
                          actions={
                            item.read
                              ? [<Tag key="read">已读</Tag>]
                              : [
                                  <Button
                                    key="mark"
                                    type="link"
                                    size="small"
                                    onClick={() => handleMarkRead(item.id)}
                                  >
                                    标为已读
                                  </Button>,
                                ]
                          }
                        >
                          <List.Item.Meta
                            title={
                              <Space size={6}>
                                <Tag color={SEVERITY_COLORS[item.severity] ?? 'default'}>{item.category}</Tag>
                                <Typography.Text strong={!item.read}>{item.title}</Typography.Text>
                              </Space>
                            }
                            description={
                              <div>
                                <div>{item.content}</div>
                                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                                  {item.channelType} · {item.deliveryStatus} · {item.createdAt}
                                </Typography.Text>
                              </div>
                            }
                          />
                        </List.Item>
                      )}
                    />
                  )}
                  {hasMore && nextCursor && (
                    <div style={{ textAlign: 'center', marginTop: 12 }}>
                      <Button onClick={() => loadInbox(nextCursor, true)} loading={loading}>
                        加载更多（游标分页）
                      </Button>
                    </div>
                  )}
                </div>
              ),
            },
            {
              key: 'channels',
              label: '通知渠道配置',
              children: (
                <Space direction="vertical" style={{ width: '100%' }} size="middle">
                  <List
                    size="small"
                    bordered
                    dataSource={channels}
                    locale={{ emptyText: '暂未配置外部通知渠道（默认仅站内信）' }}
                    renderItem={(ch) => (
                      <List.Item>
                        <List.Item.Meta
                          title={
                            <Space>
                              <Tag color={ch.enabled ? 'green' : 'default'}>{ch.channelType}</Tag>
                              <span>{ch.channelName}</span>
                            </Space>
                          }
                          description={ch.endpointUrl || '未配置外部 Webhook/端点 URL'}
                        />
                      </List.Item>
                    )}
                  />
                  <Form form={channelForm} layout="vertical" initialValues={{ channelType: 'WEBHOOK', enabled: true }}>
                    <Form.Item name="channelType" label="渠道类型" rules={[{ required: true }]}>
                      <Select
                        options={[
                          { label: 'Webhook', value: 'WEBHOOK' },
                          { label: '企业微信 (WEWORK)', value: 'WEWORK' },
                          { label: '钉钉 (DINGTALK)', value: 'DINGTALK' },
                          { label: '飞书 (FEISHU)', value: 'FEISHU' },
                          { label: '邮件 (EMAIL)', value: 'EMAIL' },
                          { label: '短信 (SMS)', value: 'SMS' },
                        ]}
                      />
                    </Form.Item>
                    <Form.Item name="channelName" label="渠道名称" rules={[{ required: true, message: '请输入渠道名称' }]}>
                      <Input placeholder="例如：安全告警飞书群机器人" />
                    </Form.Item>
                    <Form.Item name="endpointUrl" label="回调地址（仅限 http/https）">
                      <Input placeholder="https://hooks.example.com/iam-alerts" />
                    </Form.Item>
                    <Form.Item name="enabled" label="启用该渠道" valuePropName="checked">
                      <Switch />
                    </Form.Item>
                    <Button type="primary" onClick={handleSaveChannel}>
                      保存渠道配置
                    </Button>
                  </Form>
                </Space>
              ),
            },
          ]}
        />
      </Drawer>
    </>
  )
}
