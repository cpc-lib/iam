import { useState } from 'react'
import { BranchesOutlined, CheckCircleOutlined, ClockCircleOutlined, CloseCircleOutlined, TeamOutlined, UserOutlined } from '@ant-design/icons'
import { Button, Card, Segmented, Space, Tag } from 'antd'
import type { LeaveRequestItem } from '@/api/identity/leaveRequests'
import { BpmnViewer } from './BpmnViewer'
import { buildLeaveBpmnHighlight, getLeaveBpmnXml } from './leaveBpmn'

interface LeaveApprovalFlowPanelProps {
  record: LeaveRequestItem
  isSelf: boolean
  urgedAt?: string
  onUrge?: (record: LeaveRequestItem) => void
  onApprove?: (record: LeaveRequestItem) => void
  onReject?: (record: LeaveRequestItem) => void
}

type NodeState = 'passed' | 'pending' | 'rejected' | 'waiting' | 'skipped'

const STATE_BADGE: Record<NodeState, { color: string; label: string; border: string; headerBg: string }> = {
  passed: { color: 'success', label: '已通过', border: 'border-emerald-400', headerBg: 'bg-emerald-500' },
  pending: { color: 'processing', label: '审批中（当前节点）', border: 'border-blue-500 ring-2 ring-blue-100', headerBg: 'bg-orange-500' },
  rejected: { color: 'error', label: '已驳回', border: 'border-red-400', headerBg: 'bg-red-500' },
  waiting: { color: 'default', label: '待流转', border: 'border-slate-200', headerBg: 'bg-slate-400' },
  skipped: { color: 'default', label: '未命中条件', border: 'border-slate-200 opacity-55', headerBg: 'bg-slate-300' },
}

export function LeaveApprovalFlowPanel({
  record,
  isSelf,
  urgedAt,
  onUrge,
  onApprove,
  onReject,
}: LeaveApprovalFlowPanelProps) {
  const [viewMode, setViewMode] = useState<'dingtalk' | 'bpmn'>('dingtalk')

  const overThreeDays = record.workingDays > 3
  const isApproved = record.status === 'APPROVED'
  const isRejected = record.status === 'REJECTED'
  const isPending = record.status === 'PENDING_APPROVAL'
  const isCancelled = record.status === 'CANCELLED'

  const startState: NodeState = isCancelled ? 'waiting' : 'passed'
  const supervisorState: NodeState = isApproved
    ? 'passed'
    : isRejected
      ? 'rejected'
      : isPending
        ? 'pending'
        : 'waiting'
  const directorState: NodeState = !overThreeDays
    ? 'skipped'
    : isApproved
      ? 'passed'
      : 'waiting'
  const endState: NodeState = isApproved ? 'passed' : isRejected ? 'rejected' : 'waiting'

  const renderStatusIcon = (state: NodeState) => {
    if (state === 'passed') return <CheckCircleOutlined />
    if (state === 'pending') return <ClockCircleOutlined />
    if (state === 'rejected') return <CloseCircleOutlined />
    return <UserOutlined />
  }

  return (
    <Card
      size="small"
      title="审批流程图（实时节点高亮）"
      extra={
        <Segmented<'dingtalk' | 'bpmn'>
          size="small"
          value={viewMode}
          onChange={setViewMode}
          options={[
            { label: '钉钉式审批图', value: 'dingtalk' },
            { label: 'BPMN 2.0 流程图', value: 'bpmn' },
          ]}
        />
      }
    >
      {viewMode === 'dingtalk' ? (
        <div className="flex flex-col items-center overflow-x-auto rounded-lg bg-slate-50 px-4 py-6">
          {/* 发起人 */}
          <div className={`w-64 overflow-hidden rounded-xl border bg-white shadow-sm ${STATE_BADGE[startState].border}`}>
            <div className="flex items-center justify-between bg-slate-600 px-3 py-1.5 text-xs font-medium text-white">
              <Space size={6}>
                <TeamOutlined />
                <span>发起人</span>
              </Space>
              <Tag color={STATE_BADGE[startState].color} className="!m-0">
                {isCancelled ? '已撤销' : '已提交'}
              </Tag>
            </div>
            <div className="px-3 py-2 text-xs text-slate-600">
              提交请假单 · 共 <strong>{record.workingDays} 个工作日</strong>
            </div>
          </div>

          <div className="h-5 w-0.5 bg-emerald-400" />

          {/* 直属主管审批 */}
          <div className={`w-64 overflow-hidden rounded-xl border-2 bg-white shadow-sm ${STATE_BADGE[supervisorState].border}`}>
            <div className={`flex items-center justify-between px-3 py-1.5 text-xs font-medium text-white ${STATE_BADGE[supervisorState].headerBg}`}>
              <Space size={6}>
                {renderStatusIcon(supervisorState)}
                <span>直属主管审批</span>
              </Space>
              <Tag color={STATE_BADGE[supervisorState].color} className="!m-0">
                {STATE_BADGE[supervisorState].label}
              </Tag>
            </div>
            <div className="space-y-2 px-3 py-2.5 text-xs text-slate-600">
              <div>审批策略：直属第 1 级主管 · 或签</div>
              {isPending && isSelf && onUrge && (
                <Button type="primary" size="small" block onClick={() => onUrge(record)}>
                  {urgedAt ? `已催办主管 (${urgedAt})` : '催办此节点'}
                </Button>
              )}
              {isPending && !isSelf && (onApprove || onReject) && (
                <Space className="w-full" size="small">
                  {onApprove && (
                    <Button type="primary" size="small" onClick={() => onApprove(record)}>
                      同意
                    </Button>
                  )}
                  {onReject && (
                    <Button danger size="small" onClick={() => onReject(record)}>
                      驳回
                    </Button>
                  )}
                </Space>
              )}
            </div>
          </div>

          <div className={`h-5 w-0.5 ${isApproved ? 'bg-emerald-400' : 'bg-slate-300'}`} />

          {/* 钉钉式条件分支 */}
          <div className="mb-2">
            <Tag icon={<BranchesOutlined />} color="green">
              条件分流（当前请假 {record.workingDays} 个工作日 → 命中{overThreeDays ? '「超过 3 天」' : '「3 天及以内」'}分支）
            </Tag>
          </div>

          <div className="flex items-start justify-center gap-6 border-y-2 border-slate-300 px-4 py-4">
            {/* 左分支：超过 3 个工作日 */}
            <div className={`flex flex-col items-center ${overThreeDays ? '' : 'opacity-50'}`}>
              <div
                className={`w-56 overflow-hidden rounded-xl border bg-white shadow-sm ${
                  overThreeDays ? 'border-emerald-500 ring-2 ring-emerald-100' : 'border-slate-200'
                }`}
              >
                <div className="flex items-center justify-between bg-emerald-500 px-3 py-1.5 text-xs font-medium text-white">
                  <Space size={4}>
                    <BranchesOutlined />
                    <span>超过 3 个工作日</span>
                  </Space>
                  <span>{overThreeDays ? '已命中' : '未命中'}</span>
                </div>
                <div className="px-3 py-2 text-xs font-medium text-emerald-700">请假工作日 &gt; 3 天</div>
              </div>

              <div className={`h-4 w-0.5 ${overThreeDays && isApproved ? 'bg-emerald-400' : 'bg-slate-300'}`} />

              <div className={`w-56 overflow-hidden rounded-xl border bg-white shadow-sm ${STATE_BADGE[directorState].border}`}>
                <div className={`flex items-center justify-between px-3 py-1.5 text-xs font-medium text-white ${STATE_BADGE[directorState].headerBg}`}>
                  <Space size={6}>
                    {renderStatusIcon(directorState)}
                    <span>部门总监复核</span>
                  </Space>
                  <Tag color={STATE_BADGE[directorState].color} className="!m-0">
                    {STATE_BADGE[directorState].label}
                  </Tag>
                </div>
                <div className="px-3 py-2 text-xs text-slate-600">审批策略：第 2 级主管 / 指定岗位</div>
              </div>
            </div>

            {/* 右分支：3 个工作日及以内 */}
            <div className={`flex flex-col items-center ${!overThreeDays ? '' : 'opacity-50'}`}>
              <div
                className={`w-56 overflow-hidden rounded-xl border bg-white shadow-sm ${
                  !overThreeDays ? 'border-emerald-500 ring-2 ring-emerald-100' : 'border-slate-200'
                }`}
              >
                <div className="flex items-center justify-between bg-emerald-500 px-3 py-1.5 text-xs font-medium text-white">
                  <Space size={4}>
                    <BranchesOutlined />
                    <span>3 个工作日及以内</span>
                  </Space>
                  <span>{!overThreeDays ? '已命中' : '未命中'}</span>
                </div>
                <div className="px-3 py-2 text-xs font-medium text-emerald-700">请假工作日 &lt;= 3 天</div>
              </div>

              <div className={`h-4 w-0.5 ${!overThreeDays && isApproved ? 'bg-emerald-400' : 'bg-slate-300'}`} />

              <div className="rounded-lg border border-dashed border-slate-300 bg-white px-4 py-3 text-xs text-slate-500">
                无需二级复核，主管同意后直接通过
              </div>
            </div>
          </div>

          <div className={`h-5 w-0.5 ${isApproved ? 'bg-emerald-400' : 'bg-slate-300'}`} />

          {/* 流程结束 */}
          <div className="flex flex-col items-center">
            <Tag color={STATE_BADGE[endState].color} className="!m-0 px-3 py-0.5">
              {isApproved ? '审批已通过 · 流程结束' : isRejected ? '审批已驳回 · 流程终止' : '流程结束'}
            </Tag>
          </div>
        </div>
      ) : (
        <div className="space-y-2">
          <div className="flex justify-end">
            <Space size="small">
              <Tag color="success">绿色：已通过</Tag>
              <Tag color="processing">蓝色：待审批</Tag>
              <Tag color="error">红色：已驳回</Tag>
            </Space>
          </div>
          <BpmnViewer
            bpmnXml={getLeaveBpmnXml()}
            highlight={buildLeaveBpmnHighlight(record)}
            height={320}
          />
        </div>
      )}
    </Card>
  )
}
