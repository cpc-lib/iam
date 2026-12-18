import {
  ApartmentOutlined,
  ArrowRightOutlined,
  AuditOutlined,
  CalendarOutlined,
  CheckCircleOutlined,
  QuestionCircleOutlined,
  SafetyCertificateOutlined,
  ScheduleOutlined,
  ShareAltOutlined,
  TeamOutlined,
  UserOutlined,
} from '@ant-design/icons'
import { Card, Col, Empty, Row, Statistic } from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { listApprovalRequests } from '@/api/identity/approvals'
import { listLeaveRequests } from '@/api/identity/leaveRequests'
import { getRoles } from '@/api/identity/roles'
import { getUserCount } from '@/api/identity/users'
import { listTeams } from '@/api/organization/teams'
import { listShares } from '@/api/sharing/shares'
import { useAuthStore } from '@/stores/auth'
import { flattenNavItems, useNavigationStore } from '@/stores/navigation'
import { cn } from '@/utils/cn'
import { dayjs } from '@/utils/dayjs'

const STATS = [
  {
    key: 'users',
    title: '用户',
    icon: UserOutlined,
    path: '/identity/users',
    color: 'from-blue-500 to-sky-400',
  },
  {
    key: 'roles',
    title: '角色',
    icon: SafetyCertificateOutlined,
    path: '/identity/roles',
    color: 'from-violet-500 to-fuchsia-400',
  },
  {
    key: 'teams',
    title: '团队',
    icon: TeamOutlined,
    path: '/organization/teams',
    color: 'from-emerald-500 to-teal-400',
  },
  {
    key: 'shares',
    title: '分享',
    icon: ShareAltOutlined,
    path: '/sharing/shares',
    color: 'from-amber-500 to-orange-400',
  },
  {
    key: 'pendingApprovals',
    title: '待审批申请',
    icon: CheckCircleOutlined,
    path: '/identity/approvals',
    color: 'from-rose-500 to-pink-400',
  },
]

const QUICK_LINKS = [
  {
    path: '/identity/leave-requests',
    title: '请假申请与审批',
    description: '按工作日发起请假、查看 BPMN 审批流程图与催办处理',
    icon: CalendarOutlined,
    color: 'bg-cyan-50 text-cyan-600',
  },
  {
    path: '/identity/approvals',
    title: '审批工作台',
    description: '集中查看待我审批、我发起的与全部审批单',
    icon: CheckCircleOutlined,
    color: 'bg-rose-50 text-rose-500',
  },
  {
    path: '/workflow/models',
    title: 'BPMN 流程图',
    description: '设计与查看可视化 BPMN 2.0 审批流程模型',
    icon: ApartmentOutlined,
    color: 'bg-indigo-50 text-indigo-500',
  },
  {
    path: '/identity/users',
    title: '用户管理',
    description: '开通账号身份、维护多部门任职与角色绑定',
    icon: UserOutlined,
    color: 'bg-blue-50 text-blue-500',
  },
  {
    path: '/identity/roles',
    title: '角色与权限配置',
    description: '统一配置菜单可见性与后端 API 操作权限',
    icon: SafetyCertificateOutlined,
    color: 'bg-violet-50 text-violet-500',
  },
  {
    path: '/organization/teams',
    title: '团队协作管理',
    description: '维护项目团队层级、成员与团队角色授权',
    icon: TeamOutlined,
    color: 'bg-emerald-50 text-emerald-500',
  },
  {
    path: '/authorization/explain',
    title: '在线授权模拟与决策解释',
    description: '事前仿真试算授权结论或追溯历史决策链',
    icon: QuestionCircleOutlined,
    color: 'bg-sky-50 text-sky-500',
  },
  {
    path: '/audit/logs',
    title: '审计日志与链校验',
    description: '追踪核心变更操作并校验防篡改摘要链',
    icon: AuditOutlined,
    color: 'bg-amber-50 text-amber-500',
  },
  {
    path: '/system/jobs',
    title: '调度中心',
    description: '管理平台后台作业与对账执行',
    icon: ScheduleOutlined,
    color: 'bg-indigo-50 text-indigo-500',
  },
]

export default function DashboardPage() {
  const navigate = useNavigate()
  const user = useAuthStore((s) => s.user)
  const navSchema = useNavigationStore((s) => s.schema)
  const navLoaded = useNavigationStore((s) => s.status === 'ready')
  const today = dayjs().format('YYYY年MM月DD日 dddd')

  const [statsCount, setStatsCount] = useState<Record<string, number | string>>({
    users: '—',
    roles: '—',
    teams: '—',
    shares: '—',
    pendingApprovals: '—',
  })

  // DEF-181 + AGENTS.md §4.3: 依据服务端下发的导航元数据裁剪卡片与快捷入口，零前端硬编码角色判断
  const allowedPaths = useMemo(() => {
    const flat = flattenNavItems(navSchema)
    return new Set(flat.map((item) => item.path).filter((p): p is string => Boolean(p)))
  }, [navSchema])

  const visibleStats = useMemo(() => {
    if (!navLoaded || allowedPaths.size === 0) return STATS
    const matched = STATS.filter((stat) => allowedPaths.has(stat.path))
    return matched.length > 0 ? matched : STATS
  }, [navLoaded, allowedPaths])

  const visibleQuickLinks = useMemo(() => {
    if (!navLoaded || allowedPaths.size === 0) return QUICK_LINKS
    return QUICK_LINKS.filter((link) => allowedPaths.has(link.path))
  }, [navLoaded, allowedPaths])

  useEffect(() => {
    let cancelled = false
    async function loadStats() {
      const tenantId = user?.tenantId
      if (!tenantId) return
      const [usersRes, rolesRes, teamsRes, sharesRes, approvalsRes, leavesRes] =
        await Promise.allSettled([
          getUserCount(),
          getRoles(),
          listTeams(),
          listShares(),
          listApprovalRequests(tenantId, 'PENDING'),
          listLeaveRequests({ status: 'PENDING_APPROVAL', page: 1, pageSize: 100 }),
        ])
      if (cancelled) return
      const currentUid = user?.userId ? String(user.userId) : ''
      const pendingLeaveForMe =
        leavesRes.status === 'fulfilled'
          ? leavesRes.value.items.filter((item) => !currentUid || String(item.applicantUserId) !== currentUid).length
          : 0
      const pendingPermissionTotal =
        approvalsRes.status === 'fulfilled' ? Number(approvalsRes.value.length) : 0
      setStatsCount({
        users: usersRes.status === 'fulfilled' ? usersRes.value : '—',
        roles: rolesRes.status === 'fulfilled' ? rolesRes.value.length : '—',
        teams: teamsRes.status === 'fulfilled' ? teamsRes.value.length : '—',
        shares: sharesRes.status === 'fulfilled' ? sharesRes.value.length : '—',
        pendingApprovals:
          approvalsRes.status === 'fulfilled' || leavesRes.status === 'fulfilled'
            ? Number(pendingPermissionTotal) + Number(pendingLeaveForMe)
            : '—',
      })
    }
    void loadStats()
    return () => {
      cancelled = true
    }
  }, [user?.tenantId, user?.userId])

  const greetingName = user?.displayName || user?.tenantCode || '用户'

  return (
    <div className="space-y-6">
      <div className="rounded-2xl bg-gradient-to-r from-blue-500 to-indigo-500 px-8 py-7 text-white shadow-lg shadow-blue-100">
        <div className="text-2xl font-semibold">你好，{greetingName}</div>
        <div className="mt-1 text-sm text-blue-100">
          欢迎回到 {user?.tenantCode ? `${user.tenantCode} 租户` : 'IAM 控制台'} · {today}
        </div>
      </div>

      <Row gutter={[16, 16]}>
        {visibleStats.map((stat) => {
          const Icon = stat.icon
          const count = statsCount[stat.key] ?? '—'
          return (
            <Col key={stat.key} xs={24} sm={12} md={8} xl={4} className="min-w-[200px] flex-1">
              <Card
                hoverable
                className="rounded-2xl"
                onClick={() => navigate(stat.path)}
                aria-label={`查看${stat.title}`}
              >
                <div className="flex items-center justify-between">
                  <Statistic title={stat.title} value={count} />
                  <div
                    className={cn(
                      'flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br text-white',
                      stat.color,
                    )}
                  >
                    <Icon className="text-xl" />
                  </div>
                </div>
              </Card>
            </Col>
          )
        })}
      </Row>

      <Card title="快速开始" className="rounded-2xl">
        {visibleQuickLinks.length === 0 ? (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无可用快捷入口" />
        ) : (
          <div className="divide-y divide-slate-50">
            {visibleQuickLinks.map((link) => {
              const Icon = link.icon
              return (
                <button
                  key={link.path}
                  type="button"
                  onClick={() => navigate(link.path)}
                  className="flex w-full cursor-pointer items-center gap-4 rounded-lg px-2 py-3 text-left transition hover:bg-slate-50"
                >
                  <span
                    className={cn('flex h-10 w-10 items-center justify-center rounded-xl', link.color)}
                  >
                    <Icon className="text-lg" />
                  </span>
                  <span className="flex-1">
                    <span className="block text-sm font-medium text-slate-700">{link.title}</span>
                    <span className="block text-xs text-slate-400">{link.description}</span>
                  </span>
                  <ArrowRightOutlined className="text-slate-300" />
                </button>
              )
            })}
          </div>
        )}
      </Card>
    </div>
  )
}
