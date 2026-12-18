export type AppLocale = 'zh-CN' | 'en-US'
export type WorkspaceScope = 'ALL' | 'PLATFORM' | 'TENANT'

const MESSAGES: Record<AppLocale, Record<string, string>> = {
  'zh-CN': {
    'app.title': 'IAM 控制台',
    'workspace.all': '全部视图',
    'workspace.platform': '平台运营',
    'workspace.tenant': '租户管理',
    'nav.profile': '个人中心',
    'nav.changePassword': '修改密码',
    'nav.logout': '退出登录',
    'nav.dashboard': '工作台',
    'nav.toggleSider': '切换侧边栏',
    'logout.confirmTitle': '退出登录',
    'logout.confirmContent': '确定要退出当前账号吗？',
    'common.ok': '确定',
    'common.cancel': '取消',
  },
  'en-US': {
    'app.title': 'IAM Console',
    'workspace.all': 'All',
    'workspace.platform': 'Platform Ops',
    'workspace.tenant': 'Tenant Admin',
    'nav.profile': 'Profile',
    'nav.changePassword': 'Password',
    'nav.logout': 'Sign Out',
    'nav.dashboard': 'Dashboard',
    'nav.toggleSider': 'Toggle sidebar',
    'logout.confirmTitle': 'Sign Out',
    'logout.confirmContent': 'Are you sure you want to sign out of this session?',
    'common.ok': 'Confirm',
    'common.cancel': 'Cancel',
  },
}

export const PLATFORM_CONTROL_PLANE_PATHS = new Set([
  '/system/tenants',
  '/system/tenant-bootstrap',
  '/system/jobs',
  '/system/dead-letters',
  '/system/outbox-events',
])

export function translate(locale: AppLocale, key: string): string {
  return MESSAGES[locale]?.[key] ?? MESSAGES['zh-CN'][key] ?? key
}
