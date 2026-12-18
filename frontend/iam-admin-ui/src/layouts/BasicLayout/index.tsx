import { useEffect, useMemo, useState } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  GlobalOutlined,
  KeyOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  UserOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Avatar,
  Breadcrumb,
  Button,
  Dropdown,
  Form,
  Input,
  Layout,
  Menu,
  Modal,
  Segmented,
  Space,
  Tag,
} from 'antd'
import type { MenuProps } from 'antd'
import type { NavSchema } from '@/constants/navigation'
import { PLATFORM_CONTROL_PLANE_PATHS, translate, type WorkspaceScope } from '@/i18n'
import { useAuthStore } from '@/stores/auth'
import { buildMenuItems, flattenNavItems, getActiveKey, useNavigationStore } from '@/stores/navigation'
import { useUiStore } from '@/stores/ui'
import { NotificationCenterButton } from '@/components/NotificationCenterDrawer'

const { Sider, Header, Content } = Layout

/** 修改密码：始终使用弹窗（产品偏好：不在页面上内联展示密码表单）；forced=true 时为 DEF-173 ④ RESET_REQUIRED 强制改密模式 */
function ChangePasswordModal({
  open,
  forced = false,
  onClose,
  onForceLogout,
}: {
  open: boolean
  forced?: boolean
  onClose: () => void
  onForceLogout?: () => void
}) {
  const { message } = App.useApp()
  const navigate = useNavigate()
  const changePassword = useAuthStore((s) => s.changePassword)
  const [submitting, setSubmitting] = useState(false)
  const [form] = Form.useForm<{
    currentPassword: string
    newPassword: string
    confirmPassword: string
  }>()

  const handleClose = () => {
    if (forced) return
    form.resetFields()
    onClose()
  }

  const handleOk = async () => {
    let values: { currentPassword: string; newPassword: string; confirmPassword: string }
    try {
      values = await form.validateFields()
    } catch {
      return
    }

    setSubmitting(true)
    try {
      const result = await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      })
      if (result.outcome === 'failed') {
        message.error(result.message)
        return
      }
      form.resetFields()
      onClose()
      if (result.outcome === 'reauth-required') {
        message.warning('密码已修改，请重新登录')
        navigate('/login', { replace: true })
        return
      }
      message.success('密码已修改，其他会话已退出')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal
      title={forced ? '首次登录 / 重置后须立即修改密码' : '修改密码'}
      open={open}
      onOk={handleOk}
      onCancel={forced ? undefined : handleClose}
      closable={!forced}
      maskClosable={!forced}
      keyboard={!forced}
      footer={
        forced ? (
          <Space>
            {onForceLogout && (
              <Button onClick={onForceLogout}>退出登录</Button>
            )}
            <Button type="primary" loading={submitting} onClick={() => void handleOk()}>
              确认修改并继续
            </Button>
          </Space>
        ) : undefined
      }
      okText="确认修改"
      cancelText="取消"
      confirmLoading={submitting}
      destroyOnClose
    >
      {forced && (
        <Alert
          type="warning"
          showIcon
          className="mb-3"
          message="密码安全策略要求"
          description="您的密码已被管理员重置或标记为 RESET_REQUIRED，必须先设置新的个人密码后方可继续操作系统。"
        />
      )}
      <Form form={form} layout="vertical" className="pt-2">
        <Form.Item
          name="currentPassword"
          label="当前密码"
          rules={[{ required: true, message: '请输入当前密码' }]}
        >
          <Input.Password placeholder="请输入当前密码" autoComplete="current-password" />
        </Form.Item>
        <Form.Item
          name="newPassword"
          label="新密码"
          dependencies={['currentPassword']}
          rules={[
            { required: true, message: '请输入新密码' },
            ({ getFieldValue }) => ({
              validator(_, value: string | undefined) {
                if (!value) return Promise.resolve()
                const normalized = value.normalize('NFC')
                const length = Array.from(normalized).length
                if (length < 8 || length > 128) {
                  return Promise.reject(new Error('新密码长度须为 8–128 个字符'))
                }
                if (normalized === String(getFieldValue('currentPassword') ?? '').normalize('NFC')) {
                  return Promise.reject(new Error('新密码不能与当前密码相同'))
                }
                return Promise.resolve()
              },
            }),
          ]}
        >
          <Input.Password placeholder="8–128 个字符" autoComplete="new-password" />
        </Form.Item>
        <Form.Item
          name="confirmPassword"
          label="确认新密码"
          dependencies={['newPassword']}
          rules={[
            { required: true, message: '请再次输入新密码' },
            ({ getFieldValue }) => ({
              validator(_, value) {
                if (
                  !value ||
                  String(getFieldValue('newPassword') ?? '').normalize('NFC') ===
                    String(value).normalize('NFC')
                ) {
                  return Promise.resolve()
                }
                return Promise.reject(new Error('两次输入的密码不一致'))
              },
            }),
          ]}
        >
          <Input.Password placeholder="请再次输入新密码" autoComplete="new-password" />
        </Form.Item>
      </Form>
    </Modal>
  )
}

export function BasicLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { modal } = App.useApp()

  const collapsed = useUiStore((s) => s.siderCollapsed)
  const toggleSider = useUiStore((s) => s.toggleSider)
  const locale = useUiStore((s) => s.locale)
  const setLocale = useUiStore((s) => s.setLocale)
  const workspace = useUiStore((s) => s.workspace)
  const setWorkspace = useUiStore((s) => s.setWorkspace)
  const t = (key: string) => translate(locale, key)

  const schema = useNavigationStore((s) => s.schema)
  const loadNavigation = useNavigationStore((s) => s.load)

  const user = useAuthStore((s) => s.user)
  const logout = useAuthStore((s) => s.logout)

  const [passwordModalOpen, setPasswordModalOpen] = useState(false)
  const mustResetPassword = Boolean(user?.passwordResetRequired)

  useEffect(() => {
    loadNavigation()
  }, [loadNavigation])

  const flatItems = useMemo(() => flattenNavItems(schema), [schema])
  // DEF-179 ①②: Determine whether server navigation metadata exposes platform control-plane routes (zero hardcoded roles).
  const hasPlatformWorkspace = useMemo(
    () => flatItems.some((item) => Boolean(item.path && PLATFORM_CONTROL_PLANE_PATHS.has(item.path))),
    [flatItems],
  )
  const effectiveWorkspace: WorkspaceScope = hasPlatformWorkspace ? workspace : 'ALL'

  const filteredSchema = useMemo<NavSchema>(() => {
    if (effectiveWorkspace === 'ALL') return schema
    const keepItem = (path?: string) => {
      if (!path) return false
      const isPlatform = PLATFORM_CONTROL_PLANE_PATHS.has(path)
      return effectiveWorkspace === 'PLATFORM' ? isPlatform : !isPlatform
    }
    const next: NavSchema = []
    for (const node of schema) {
      if ('items' in node && Array.isArray(node.items)) {
        const items = node.items.filter((item) => keepItem(item.path))
        if (items.length > 0) {
          next.push({ ...node, items })
        }
      } else if (!('items' in node) && keepItem(node.path)) {
        next.push(node)
      }
    }
    return next
  }, [effectiveWorkspace, schema])

  const menuItems = useMemo(() => buildMenuItems(filteredSchema), [filteredSchema])
  const activeKey = getActiveKey(schema, location.pathname) ?? location.pathname
  const currentItem = flatItems.find((item) => item.path === location.pathname)

  // 当登录用户无仪表盘权限且处于首页或仪表盘时，自动平滑重定向到其首个可用功能菜单
  useEffect(() => {
    if (flatItems.length > 0) {
      const hasDashboard = flatItems.some((item) => item.path === '/dashboard')
      const firstPath = flatItems[0]?.path
      if (
        !hasDashboard &&
        firstPath &&
        firstPath.startsWith('/') &&
        !firstPath.startsWith('//') &&
        (location.pathname === '/' || location.pathname === '/dashboard')
      ) {
        navigate(firstPath, { replace: true })
      }
    }
  }, [flatItems, location.pathname, navigate])

  const handleMenuClick: MenuProps['onClick'] = (info) => {
    const target = flatItems.find((item) => item.key === info.key)
    if (
      target &&
      target.path &&
      target.path.startsWith('/') &&
      !target.path.startsWith('//') &&
      target.path !== location.pathname
    ) {
      navigate(target.path)
    }
  }

  const handleLogout = () => {
    modal.confirm({
      title: t('logout.confirmTitle'),
      content: t('logout.confirmContent'),
      okText: t('common.ok'),
      cancelText: t('common.cancel'),
      onOk: async () => {
        await logout()
        navigate('/login', { replace: true })
      },
    })
  }

  const userMenuItems: MenuProps['items'] = [
    { key: 'profile', icon: <UserOutlined />, label: t('nav.profile') },
    { key: 'change-password', icon: <KeyOutlined />, label: t('nav.changePassword') },
    { type: 'divider' },
    { key: 'logout', icon: <LogoutOutlined />, label: t('nav.logout'), danger: true },
  ]

  const handleUserMenuClick: MenuProps['onClick'] = (info) => {
    if (info.key === 'profile') {
      navigate('/profile')
    }
    if (info.key === 'change-password') {
      setPasswordModalOpen(true)
    }
    if (info.key === 'logout') {
      handleLogout()
    }
  }

  const breadcrumbItems = currentItem
    ? currentItem.groupTitle
      ? [{ title: currentItem.groupTitle }, { title: currentItem.title }]
      : [{ title: currentItem.title }]
    : location.pathname === '/profile'
      ? [{ title: '个人中心' }]
      : [{ title: '工作台' }]

  return (
    <Layout className="h-screen overflow-hidden">
      <Sider
        theme="light"
        width={224}
        collapsed={collapsed}
        className="border-r border-slate-100 flex flex-col h-full"
      >
        <div className="flex h-16 shrink-0 items-center gap-2 overflow-hidden px-4 border-b border-slate-100">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-indigo-600 text-white">
            <svg
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
              className="h-5 w-5"
            >
              <path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z" />
              <path d="m9 12 2 2 4-4" />
            </svg>
          </div>
          {!collapsed && (
            <span className="whitespace-nowrap text-base font-semibold text-slate-800">
              {t('app.title')}
            </span>
          )}
        </div>
        <div className="flex-1 min-h-0 overflow-y-auto overflow-x-hidden">
          <Menu
            mode="inline"
            items={menuItems}
            selectedKeys={[activeKey]}
            onClick={handleMenuClick}
            className="border-r-0"
          />
        </div>
      </Sider>
      <Layout className="min-w-0 flex-1 flex flex-col overflow-hidden bg-slate-50">
        <Header className="flex shrink-0 items-center justify-between border-b border-slate-100 bg-white">
          <div className="flex items-center gap-3">
            <Button
              type="text"
              icon={collapsed ? <MenuUnfoldOutlined /> : <MenuFoldOutlined />}
              onClick={toggleSider}
              aria-label={t('nav.toggleSider')}
            />
            <Breadcrumb items={breadcrumbItems} />
            {hasPlatformWorkspace && (
              <Segmented
                size="small"
                value={effectiveWorkspace}
                onChange={(val) => setWorkspace(val as WorkspaceScope)}
                options={[
                  { label: t('workspace.all'), value: 'ALL' },
                  { label: t('workspace.platform'), value: 'PLATFORM' },
                  { label: t('workspace.tenant'), value: 'TENANT' },
                ]}
              />
            )}
          </div>
          <Space size={12}>
            {user?.tenantCode && <Tag color="blue">{user.tenantCode}</Tag>}
            <NotificationCenterButton />
            <Button
              type="text"
              size="small"
              icon={<GlobalOutlined />}
              onClick={() => setLocale(locale === 'zh-CN' ? 'en-US' : 'zh-CN')}
            >
              {locale === 'zh-CN' ? 'EN' : '中文'}
            </Button>
            <Button
              type="text"
              icon={<KeyOutlined />}
              onClick={() => setPasswordModalOpen(true)}
              className="text-slate-600 hover:text-blue-600"
            >
              {t('nav.changePassword')}
            </Button>
            <Dropdown
              menu={{ items: userMenuItems, onClick: handleUserMenuClick }}
              placement="bottomRight"
            >
              <button
                type="button"
                className="flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1 transition hover:bg-slate-50"
              >
                <Avatar size={28} icon={<UserOutlined />} style={{ backgroundColor: '#2563EB' }} />
                <span className="text-sm text-slate-700">{user?.displayName ?? user?.tenantCode ?? '未登录'}</span>
              </button>
            </Dropdown>
          </Space>
        </Header>
        <Content className="min-h-0 flex-1 overflow-auto">
          <div className="p-6 min-w-0">
            <Outlet />
          </div>
        </Content>
      </Layout>
      <ChangePasswordModal
        open={mustResetPassword || passwordModalOpen}
        forced={mustResetPassword}
        onClose={() => setPasswordModalOpen(false)}
        onForceLogout={async () => {
          await logout()
          navigate('/login', { replace: true })
        }}
      />
    </Layout>
  )
}
