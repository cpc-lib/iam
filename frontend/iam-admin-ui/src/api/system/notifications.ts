import http from '@/api/client/http'

export interface CursorPage<T> {
  items: T[]
  nextCursor: string | null
  hasMore: boolean
  limit: number
}

export interface NotificationItem {
  id: string
  tenantId: string
  recipientUserId: string
  category: 'SECURITY' | 'APPROVAL' | 'SYSTEM' | 'GOVERNANCE' | 'SHARE' | string
  severity: 'INFO' | 'WARNING' | 'CRITICAL' | string
  title: string
  content: string
  actionUrl?: string | null
  channelType: string
  deliveryStatus: string
  read: boolean
  readAt?: string | null
  createdAt: string
}

export interface NotificationChannelConfig {
  id: string
  tenantId: string
  channelType: 'IN_APP' | 'EMAIL' | 'SMS' | 'WEBHOOK' | 'WEWORK' | 'DINGTALK' | 'FEISHU' | string
  channelName: string
  endpointUrl?: string | null
  enabled: boolean
  quietHoursStart?: string | null
  quietHoursEnd?: string | null
  updatedAt: string
}

export interface SendNotificationPayload {
  recipientUserId: string
  category?: string
  severity?: string
  title: string
  content: string
  actionUrl?: string
  channelType?: string
}

export interface UpsertNotificationChannelPayload {
  channelName: string
  endpointUrl?: string
  enabled: boolean
  quietHoursStart?: string
  quietHoursEnd?: string
}

export async function listMyNotifications(params?: {
  unreadOnly?: boolean
  cursor?: string | null
  limit?: number
}): Promise<CursorPage<NotificationItem>> {
  const { data } = await http.get<CursorPage<NotificationItem>>('/api/v1/notifications', {
    params: {
      unreadOnly: params?.unreadOnly ?? false,
      ...(params?.cursor ? { cursor: params.cursor } : {}),
      limit: params?.limit ?? 20,
    },
  })
  return data
}

export async function getUnreadNotificationCount(): Promise<{ unreadCount: number }> {
  const { data } = await http.get<{ unreadCount: number }>('/api/v1/notifications/unread-count')
  return data
}

export async function markNotificationRead(notificationId: string): Promise<{ updatedCount: number }> {
  const { data } = await http.post<{ updatedCount: number }>(`/api/v1/notifications/${notificationId}/read`, {})
  return data
}

export async function markAllNotificationsRead(): Promise<{ updatedCount: number }> {
  const { data } = await http.post<{ updatedCount: number }>('/api/v1/notifications/read-all', {})
  return data
}

export async function sendNotification(payload: SendNotificationPayload): Promise<NotificationItem> {
  const { data } = await http.post<NotificationItem>('/admin/v1/notifications/send', payload)
  return data
}

export async function listNotificationChannels(): Promise<NotificationChannelConfig[]> {
  const { data } = await http.get<NotificationChannelConfig[]>('/admin/v1/notifications/channels')
  return data
}

export async function upsertNotificationChannel(
  channelType: string,
  payload: UpsertNotificationChannelPayload,
): Promise<NotificationChannelConfig> {
  const { data } = await http.put<NotificationChannelConfig>(
    `/admin/v1/notifications/channels/${channelType}`,
    payload,
  )
  return data
}
