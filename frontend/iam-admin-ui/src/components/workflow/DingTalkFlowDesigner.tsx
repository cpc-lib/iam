import { forwardRef, useEffect, useImperativeHandle, useMemo, useState } from 'react'
import {
  BranchesOutlined,
  CloseOutlined,
  PlusOutlined,
  SendOutlined,
  TeamOutlined,
  UserOutlined,
} from '@ant-design/icons'
import {
  Button,
  Card,
  Divider,
  Form,
  Input,
  InputNumber,
  Popover,
  Radio,
  Select,
  Space,
  Switch,
  Tag,
  Typography,
} from 'antd'
import { getRoles } from '@/api/identity/roles'
import { listUsers } from '@/api/identity/users'
import { listPositions } from '@/api/organization/positions'
import type { RoleItem, UserDetail } from '@/types/identity'
import type { PositionItem } from '@/types/organization'
import type { ApprovalMode, AssigneeStrategy, EmptyAssigneePolicy } from '@/types/workflow'
import type { BpmnDesignerHandle } from './BpmnDesigner'

const { Text } = Typography

export interface DingTalkConditionBranch {
  id: string
  name: string
  field: 'workingDays' | 'durationHours' | 'leaveType' | 'custom'
  operator: '>' | '>=' | '<=' | '<' | '==' | '!='
  value: string
  isDefault: boolean
  customExpression?: string
  nodes: DingTalkFlowNode[]
}

export interface DingTalkFlowNode {
  id: string
  kind: 'APPROVAL' | 'CC' | 'CONDITION_GROUP'
  name: string
  assigneeStrategy: AssigneeStrategy
  userIds: string[]
  roleIds: string[]
  positionIds: string[]
  deptLevel: number
  escalateIfMissing: boolean
  approvalMode: ApprovalMode
  quorumThreshold: number
  emptyAssigneePolicy: EmptyAssigneePolicy
  fallbackUserIds: string[]
  allowReturn: boolean
  allowTransfer: boolean
  allowAddSign: boolean
  ccUserIds: string[]
  branches?: DingTalkConditionBranch[]
}

interface DingTalkFlowDesignerProps {
  initialXml: string
  processKey: string
  processName: string
  tenantId: string
  onXmlChange?: (xml: string) => void
}

const STRATEGY_META: Record<AssigneeStrategy, { label: string; color: string }> = {
  DEPT_LEADER: { label: '直属主管', color: 'blue' },
  POSITION_HOLDERS: { label: '指定岗位', color: 'purple' },
  ROLE_MEMBERS: { label: '指定角色', color: 'geekblue' },
  SPECIFIC_USERS: { label: '指定成员', color: 'orange' },
  TEAM_ADMIN: { label: '团队负责人', color: 'cyan' },
}

const APPROVAL_MODE_LABELS: Record<ApprovalMode, string> = {
  OR_SIGN: '或签（一人同意即可）',
  AND_SIGN: '会签（须全部同意）',
  QUORUM_COUNT: '人数会签（达到阈值）',
  QUORUM_PERCENT: '比例会签',
}

const CONDITION_FIELD_LABELS: Record<DingTalkConditionBranch['field'], string> = {
  workingDays: '请假工作日（天）',
  durationHours: '申请时长（小时）',
  leaveType: '请假类型',
  custom: '自定义 JUEL 表达式',
}

function escapeXmlAttr(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('"', '&quot;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
}

function escapeXmlText(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
}

function parseJsonSafe(raw: string | null): Record<string, unknown> {
  if (!raw) return {}
  try {
    return JSON.parse(raw) as Record<string, unknown>
  } catch {
    return {}
  }
}

function toStringArray(val: unknown): string[] {
  if (!Array.isArray(val)) return []
  return val.map((item) => String(item)).filter(Boolean)
}

function readAttr(el: Element, localName: string): string | null {
  return el.getAttribute(`iam:${localName}`) ?? el.getAttribute(localName)
}

function createApprovalNode(
  id: string,
  name: string,
  strategy: AssigneeStrategy = 'DEPT_LEADER',
  deptLevel = 1,
): DingTalkFlowNode {
  return {
    id,
    kind: 'APPROVAL',
    name,
    assigneeStrategy: strategy,
    userIds: [],
    roleIds: [],
    positionIds: [],
    deptLevel,
    escalateIfMissing: true,
    approvalMode: 'OR_SIGN',
    quorumThreshold: 1,
    emptyAssigneePolicy: 'BLOCK',
    fallbackUserIds: [],
    allowReturn: true,
    allowTransfer: true,
    allowAddSign: true,
    ccUserIds: [],
  }
}

function buildConditionExpression(branch: DingTalkConditionBranch): string {
  if (branch.field === 'custom' && branch.customExpression?.trim()) {
    return branch.customExpression.trim()
  }
  const val = branch.value.trim()
  if (branch.field === 'leaveType') {
    return `\${leaveType ${branch.operator} '${val || 'ANNUAL'}'}`
  }
  const numVal = val || '3'
  return `\${${branch.field} ${branch.operator} ${numVal}}`
}

function formatConditionSummary(branch: DingTalkConditionBranch): string {
  if (branch.isDefault) return '其他情况进入此分支（默认）'
  if (branch.field === 'custom') return branch.customExpression || '请配置表达式'
  const fieldName =
    branch.field === 'workingDays'
      ? '请假工作日'
      : branch.field === 'durationHours'
        ? '申请时长'
        : '请假类型'
  const unit = branch.field === 'workingDays' ? ' 天' : branch.field === 'durationHours' ? ' 小时' : ''
  return `${fieldName} ${branch.operator} ${branch.value}${unit}`
}

function parseConditionExpr(rawExpr: string): Pick<DingTalkConditionBranch, 'field' | 'operator' | 'value' | 'customExpression'> {
  const cleaned = rawExpr.trim()
  const numMatch = cleaned.match(/^\$\{\s*(workingDays|durationHours)\s*(>=|<=|==|!=|>|<)\s*(\d+(?:\.\d+)?)\s*\}$/)
  if (numMatch) {
    return {
      field: numMatch[1] as 'workingDays' | 'durationHours',
      operator: numMatch[2] as DingTalkConditionBranch['operator'],
      value: numMatch[3],
    }
  }
  const strMatch = cleaned.match(/^\$\{\s*leaveType\s*(==|!=)\s*'([^']+)'\s*\}$/)
  if (strMatch) {
    return {
      field: 'leaveType',
      operator: strMatch[1] as DingTalkConditionBranch['operator'],
      value: strMatch[2],
    }
  }
  return {
    field: 'custom',
    operator: '>',
    value: '3',
    customExpression: cleaned,
  }
}

function parseTaskElement(el: Element, fallbackIdx: number): DingTalkFlowNode {
  const local = el.localName
  const id = el.getAttribute('id') || `node_${fallbackIdx}`
  const name = el.getAttribute('name') || (local === 'serviceTask' ? '抄送人' : '审批人')
  const nodeType = readAttr(el, 'nodeType')
  const isCc = local === 'serviceTask' || nodeType === 'CC'
  const assigneeCfg = parseJsonSafe(readAttr(el, 'assigneeConfig'))
  const fallbackCfg = parseJsonSafe(readAttr(el, 'fallbackConfig'))
  const ccCfg = parseJsonSafe(readAttr(el, 'ccConfig'))
  const strategyRaw = readAttr(el, 'assigneeStrategy') as AssigneeStrategy | null
  const modeRaw = readAttr(el, 'approvalMode') as ApprovalMode | null
  const emptyRaw = readAttr(el, 'emptyAssigneePolicy') as EmptyAssigneePolicy | null

  return {
    id,
    kind: isCc ? 'CC' : 'APPROVAL',
    name,
    assigneeStrategy: strategyRaw && strategyRaw in STRATEGY_META ? strategyRaw : 'DEPT_LEADER',
    userIds: toStringArray(assigneeCfg.userIds),
    roleIds: toStringArray(assigneeCfg.roleIds),
    positionIds: toStringArray(assigneeCfg.positionIds),
    deptLevel: Number(assigneeCfg.deptLevel ?? 1) || 1,
    escalateIfMissing: Boolean(assigneeCfg.escalateIfMissing ?? true),
    approvalMode: modeRaw && modeRaw in APPROVAL_MODE_LABELS ? modeRaw : 'OR_SIGN',
    quorumThreshold: Number(readAttr(el, 'quorumThreshold') ?? '1') || 1,
    emptyAssigneePolicy: emptyRaw === 'FALLBACK_APPROVER' ? 'FALLBACK_APPROVER' : 'BLOCK',
    fallbackUserIds: toStringArray(fallbackCfg.userIds),
    allowReturn: readAttr(el, 'allowReturn') !== 'false',
    allowTransfer: readAttr(el, 'allowTransfer') !== 'false',
    allowAddSign: readAttr(el, 'allowAddSign') !== 'false',
    ccUserIds: toStringArray(ccCfg.userIds),
  }
}

function parseNodesFromBpmnXml(xml: string): DingTalkFlowNode[] {
  const defaultNode = createApprovalNode('approval_node_1', '直属主管审批', 'DEPT_LEADER', 1)
  if (!xml?.trim()) return [defaultNode]
  try {
    const parser = new DOMParser()
    const doc = parser.parseFromString(xml, 'application/xml')
    const allEls = Array.from(doc.getElementsByTagName('*'))
    const elById = new Map<string, Element>()
    const outgoing = new Map<string, Element[]>()
    const incomingCount = new Map<string, number>()

    let startId: string | null = null
    for (const el of allEls) {
      const local = el.localName
      const id = el.getAttribute('id')
      if (id && (local === 'startEvent' || local === 'endEvent' || local === 'userTask' || local === 'serviceTask' || local === 'exclusiveGateway')) {
        elById.set(id, el)
        if (local === 'startEvent') startId = id
      }
      if (local === 'sequenceFlow') {
        const src = el.getAttribute('sourceRef')
        const tgt = el.getAttribute('targetRef')
        if (src && tgt) {
          const list = outgoing.get(src) ?? []
          list.push(el)
          outgoing.set(src, list)
          incomingCount.set(tgt, (incomingCount.get(tgt) ?? 0) + 1)
        }
      }
    }

    if (!startId) {
      const linear = allEls
        .filter((e) => e.localName === 'userTask' || e.localName === 'serviceTask')
        .map((e, i) => parseTaskElement(e, i + 1))
      return linear.length > 0 ? linear : [defaultNode]
    }

    const visited = new Set<string>()
    let counter = 0

    const walkSequence = (fromId: string, stopAtId?: string): { nodes: DingTalkFlowNode[]; stoppedAt: string | null } => {
      const result: DingTalkFlowNode[] = []
      let currId: string | null = fromId

      while (currId && currId !== stopAtId && !visited.has(currId)) {
        const el = elById.get(currId)
        if (!el) break
        const local = el.localName

        if (local === 'endEvent') {
          return { nodes: result, stoppedAt: currId }
        }
        // Stop if this is a merge gateway reached from a branch
        if (stopAtId === '__MERGE__' && ((incomingCount.get(currId) ?? 0) > 1 || local === 'endEvent')) {
          return { nodes: result, stoppedAt: currId }
        }

        visited.add(currId)
        const outs: Element[] = outgoing.get(currId) ?? []

        if (local === 'userTask' || local === 'serviceTask') {
          result.push(parseTaskElement(el, ++counter))
          currId = outs[0]?.getAttribute('targetRef') ?? null
          continue
        }

        if (local === 'exclusiveGateway' && outs.length > 1) {
          const branches: DingTalkConditionBranch[] = []
          let mergeTarget: string | null = null

          outs.forEach((flowEl: Element, bIdx: number) => {
            const tgtId = flowEl.getAttribute('targetRef')
            const flowName = flowEl.getAttribute('name') || `条件 ${bIdx + 1}`
            const condEl = Array.from(flowEl.children).find((c: Element) => c.localName === 'conditionExpression')
            const rawExpr = condEl?.textContent?.trim() ?? ''
            const parsedCond = rawExpr
              ? parseConditionExpr(rawExpr)
              : { field: 'workingDays' as const, operator: '<=' as const, value: '3' }

            const branchWalk = tgtId ? walkSequence(tgtId, '__MERGE__') : { nodes: [], stoppedAt: null }
            if (branchWalk.stoppedAt && !mergeTarget) {
              mergeTarget = branchWalk.stoppedAt
            }

            branches.push({
              id: flowEl.getAttribute('id') || `branch_${++counter}`,
              name: flowName,
              field: parsedCond.field,
              operator: parsedCond.operator,
              value: parsedCond.value,
              customExpression: parsedCond.customExpression,
              isDefault: !rawExpr && bIdx === outs.length - 1,
              nodes: branchWalk.nodes,
            })
          })

          result.push({
            ...createApprovalNode(currId, el.getAttribute('name') || '条件分支'),
            kind: 'CONDITION_GROUP',
            branches,
          })

          if (mergeTarget) {
            const mergeEl = elById.get(mergeTarget)
            if (mergeEl && mergeEl.localName === 'exclusiveGateway') {
              visited.add(mergeTarget)
              const afterMerge = outgoing.get(mergeTarget) ?? []
              currId = afterMerge[0]?.getAttribute('targetRef') ?? null
            } else {
              currId = mergeTarget
            }
          } else {
            currId = null
          }
          continue
        }

        // startEvent or single-out gateway
        currId = outs[0]?.getAttribute('targetRef') ?? null
      }

      return { nodes: result, stoppedAt: currId }
    }

    const walked = walkSequence(startId)
    return walked.nodes.length > 0 ? walked.nodes : [defaultNode]
  } catch {
    return [defaultNode]
  }
}

function buildTaskXml(node: DingTalkFlowNode, safeNodeId: string): string {
  const safeNodeName = escapeXmlAttr(node.name || (node.kind === 'CC' ? '抄送人' : '审批人'))
  if (node.kind === 'CC') {
    const ccCfg = escapeXmlAttr(JSON.stringify({ userIds: node.ccUserIds }))
    return `    <bpmn:serviceTask id="${safeNodeId}" name="${safeNodeName}"
        flowable:delegateExpression="\${iamCcDelegate}"
        iam:nodeType="CC"
        iam:ccConfig="${ccCfg}"/>`
  }

  const assigneeConfig: Record<string, unknown> = {}
  if (node.assigneeStrategy === 'SPECIFIC_USERS') {
    assigneeConfig.userIds = node.userIds
  } else if (node.assigneeStrategy === 'ROLE_MEMBERS') {
    assigneeConfig.roleIds = node.roleIds
  } else if (node.assigneeStrategy === 'POSITION_HOLDERS') {
    assigneeConfig.positionIds = node.positionIds
  } else if (node.assigneeStrategy === 'DEPT_LEADER') {
    assigneeConfig.deptLevel = node.deptLevel
    assigneeConfig.escalateIfMissing = node.escalateIfMissing
  }
  const assigneeCfgAttr = escapeXmlAttr(JSON.stringify(assigneeConfig))
  const fallbackCfgAttr = escapeXmlAttr(JSON.stringify({ userIds: node.fallbackUserIds }))

  return `    <bpmn:userTask id="${safeNodeId}" name="${safeNodeName}"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="${node.approvalMode}"
        iam:quorumThreshold="${node.quorumThreshold}"
        iam:assigneeStrategy="${node.assigneeStrategy}"
        iam:assigneeConfig="${assigneeCfgAttr}"
        iam:emptyAssigneePolicy="${node.emptyAssigneePolicy}"
        iam:fallbackConfig="${fallbackCfgAttr}"
        iam:allowReturn="${node.allowReturn}"
        iam:allowTransfer="${node.allowTransfer}"
        iam:allowAddSign="${node.allowAddSign}">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>`
}

function compileDingTalkNodesToBpmnXml(
  nodes: DingTalkFlowNode[],
  processKey: string,
  processName: string,
): string {
  const safeKey = processKey || 'approval_process'
  const safeName = escapeXmlAttr(processName || '审批流程')

  const elementXmlParts: string[] = []
  const flowXmlParts: string[] = []
  const shapeXmlParts: string[] = []
  const edgeXmlParts: string[] = []

  let flowSeq = 0
  const nextFlowId = () => `flow_${++flowSeq}`

  const startX = 100
  const mainY = 200
  shapeXmlParts.push(
    `      <bpmndi:BPMNShape id="shape_startEvent" bpmnElement="startEvent"><dc:Bounds x="${startX}" y="${mainY - 18}" width="36" height="36"/></bpmndi:BPMNShape>`,
  )

  let prevId = 'startEvent'
  let prevRightX = startX + 36
  let cursorX = startX + 120

  const addFlow = (src: string, tgt: string, srcX: number, srcY: number, tgtX: number, tgtY: number, label?: string, condExpr?: string) => {
    const fId = nextFlowId()
    const nameAttr = label ? ` name="${escapeXmlAttr(label)}"` : ''
    if (condExpr) {
      flowXmlParts.push(
        `    <bpmn:sequenceFlow id="${fId}"${nameAttr} sourceRef="${src}" targetRef="${tgt}">\n      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">${escapeXmlText(condExpr)}</bpmn:conditionExpression>\n    </bpmn:sequenceFlow>`,
      )
    } else {
      flowXmlParts.push(`    <bpmn:sequenceFlow id="${fId}"${nameAttr} sourceRef="${src}" targetRef="${tgt}"/>`)
    }
    if (srcY === tgtY) {
      edgeXmlParts.push(
        `      <bpmndi:BPMNEdge id="edge_${fId}" bpmnElement="${fId}"><di:waypoint x="${srcX}" y="${srcY}"/><di:waypoint x="${tgtX}" y="${tgtY}"/></bpmndi:BPMNEdge>`,
      )
    } else {
      const midX = Math.round((srcX + tgtX) / 2)
      edgeXmlParts.push(
        `      <bpmndi:BPMNEdge id="edge_${fId}" bpmnElement="${fId}"><di:waypoint x="${srcX}" y="${srcY}"/><di:waypoint x="${midX}" y="${srcY}"/><di:waypoint x="${midX}" y="${tgtY}"/><di:waypoint x="${tgtX}" y="${tgtY}"/></bpmndi:BPMNEdge>`,
      )
    }
  }

  nodes.forEach((node, idx) => {
    const safeNodeId = node.id.replace(/[^a-zA-Z0-9_-]/g, '_') || `node_${idx + 1}`

    if (node.kind === 'CONDITION_GROUP' && node.branches && node.branches.length > 0) {
      const splitId = `${safeNodeId}_split`
      const mergeId = `${safeNodeId}_merge`
      const splitX = cursorX
      elementXmlParts.push(`    <bpmn:exclusiveGateway id="${splitId}" name="${escapeXmlAttr(node.name || '条件分流')}"/>`)
      shapeXmlParts.push(
        `      <bpmndi:BPMNShape id="shape_${splitId}" bpmnElement="${splitId}" isMarkerVisible="true"><dc:Bounds x="${splitX}" y="${mainY - 25}" width="50" height="50"/></bpmndi:BPMNShape>`,
      )
      addFlow(prevId, splitId, prevRightX, mainY, splitX, mainY)

      const branchCount = node.branches.length
      const laneHeight = 130
      const topLaneY = mainY - Math.round(((branchCount - 1) * laneHeight) / 2)
      let maxBranchEndX = splitX + 180

      const branchEndPoints: Array<{
        endId: string
        endX: number
        laneY: number
        directBranchLabel?: string
        directCondExpr?: string
      }> = []

      node.branches.forEach((branch, bIdx) => {
        const laneY = topLaneY + bIdx * laneHeight
        const condExpr = branch.isDefault ? undefined : buildConditionExpression(branch)

        if (branch.nodes.length === 0) {
          branchEndPoints.push({
            endId: splitId,
            endX: splitX + 50,
            laneY,
            directBranchLabel: branch.name,
            directCondExpr: condExpr,
          })
          return
        }

        let bPrevId = splitId
        let bPrevX = splitX + 50
        let bPrevY = mainY
        let bCursorX = splitX + 140

        branch.nodes.forEach((bNode, bnIdx) => {
          const safeBId = bNode.id.replace(/[^a-zA-Z0-9_-]/g, '_') || `${safeNodeId}_b${bIdx}_${bnIdx}`
          elementXmlParts.push(buildTaskXml(bNode, safeBId))
          shapeXmlParts.push(
            `      <bpmndi:BPMNShape id="shape_${safeBId}" bpmnElement="${safeBId}"><dc:Bounds x="${bCursorX}" y="${laneY - 40}" width="140" height="80"/></bpmndi:BPMNShape>`,
          )
          addFlow(
            bPrevId,
            safeBId,
            bPrevX,
            bPrevY,
            bCursorX,
            laneY,
            bnIdx === 0 ? branch.name : undefined,
            bnIdx === 0 ? condExpr : undefined,
          )
          bPrevId = safeBId
          bPrevX = bCursorX + 140
          bPrevY = laneY
          bCursorX += 210
        })

        maxBranchEndX = Math.max(maxBranchEndX, bPrevX + 90)
        branchEndPoints.push({ endId: bPrevId, endX: bPrevX, laneY })
      })

      elementXmlParts.push(`    <bpmn:exclusiveGateway id="${mergeId}" name="汇聚"/>`)
      shapeXmlParts.push(
        `      <bpmndi:BPMNShape id="shape_${mergeId}" bpmnElement="${mergeId}" isMarkerVisible="true"><dc:Bounds x="${maxBranchEndX}" y="${mainY - 25}" width="50" height="50"/></bpmndi:BPMNShape>`,
      )

      branchEndPoints.forEach((ep) => {
        if (ep.endId === splitId) {
          addFlow(splitId, mergeId, splitX + 50, mainY, maxBranchEndX, mainY, ep.directBranchLabel, ep.directCondExpr)
        } else {
          addFlow(ep.endId, mergeId, ep.endX, ep.laneY, maxBranchEndX, mainY)
        }
      })

      prevId = mergeId
      prevRightX = maxBranchEndX + 50
      cursorX = maxBranchEndX + 140
      return
    }

    elementXmlParts.push(buildTaskXml(node, safeNodeId))
    shapeXmlParts.push(
      `      <bpmndi:BPMNShape id="shape_${safeNodeId}" bpmnElement="${safeNodeId}"><dc:Bounds x="${cursorX}" y="${mainY - 40}" width="140" height="80"/></bpmndi:BPMNShape>`,
    )
    addFlow(prevId, safeNodeId, prevRightX, mainY, cursorX, mainY)

    prevId = safeNodeId
    prevRightX = cursorX + 140
    cursorX += 220
  })

  shapeXmlParts.push(
    `      <bpmndi:BPMNShape id="shape_endEvent" bpmnElement="endEvent"><dc:Bounds x="${cursorX}" y="${mainY - 18}" width="36" height="36"/></bpmndi:BPMNShape>`,
  )
  addFlow(prevId, 'endEvent', prevRightX, mainY, cursorX, mainY)

  return `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
                  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
                  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
                  xmlns:flowable="http://flowable.org/bpmn"
                  xmlns:iam="https://cpc-lib.github.io/iam/schema/bpmn"
                  id="Definitions_${safeKey}"
                  targetNamespace="https://cpc-lib.github.io/iam/workflow">
  <bpmn:process id="${safeKey}" name="${safeName}" isExecutable="true">
    <bpmn:startEvent id="startEvent" name="发起申请"/>
${elementXmlParts.join('\n')}
    <bpmn:endEvent id="endEvent" name="审批完成"/>
${flowXmlParts.join('\n')}
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${safeKey}">
    <bpmndi:BPMNPlane id="BPMNPlane_${safeKey}" bpmnElement="${safeKey}">
${shapeXmlParts.join('\n')}
${edgeXmlParts.join('\n')}
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`
}

type SelectionTarget =
  | { type: 'NODE'; nodeId: string; groupId?: string; branchId?: string }
  | { type: 'BRANCH'; groupId: string; branchId: string }
  | null

export const DingTalkFlowDesigner = forwardRef<BpmnDesignerHandle, DingTalkFlowDesignerProps>(
  function DingTalkFlowDesigner({ initialXml, processKey, processName, tenantId, onXmlChange }, ref) {
    const [nodes, setNodes] = useState<DingTalkFlowNode[]>(() => parseNodesFromBpmnXml(initialXml))
    const [selection, setSelection] = useState<SelectionTarget>(() => {
      const parsed = parseNodesFromBpmnXml(initialXml)
      const first = parsed[0]
      return first ? { type: 'NODE', nodeId: first.id } : null
    })
    const [roles, setRoles] = useState<RoleItem[]>([])
    const [positions, setPositions] = useState<PositionItem[]>([])
    const [users, setUsers] = useState<UserDetail[]>([])
    const [nodeForm] = Form.useForm<DingTalkFlowNode>()
    const [branchForm] = Form.useForm<DingTalkConditionBranch>()

    useEffect(() => {
      if (!tenantId) return
      let cancelled = false
      Promise.allSettled([
        getRoles(),
        listPositions(tenantId),
        listUsers({ tenantId, page: 1, size: 100 }),
      ]).then(([rRes, pRes, uRes]) => {
        if (cancelled) return
        if (rRes.status === 'fulfilled') setRoles(rRes.value)
        if (pRes.status === 'fulfilled') setPositions(pRes.value)
        if (uRes.status === 'fulfilled') setUsers(uRes.value.records)
      })
      return () => {
        cancelled = true
      }
    }, [tenantId])

    const roleMap = useMemo(
      () => new Map(roles.map((r) => [String(r.id), r.roleName || r.roleCode])),
      [roles],
    )
    const positionMap = useMemo(
      () => new Map(positions.map((p) => [String(p.id), p.name || p.code])),
      [positions],
    )
    const userMap = useMemo(
      () => new Map(users.map((u) => [String(u.userId), u.realName || u.username || u.email || String(u.userId)])),
      [users],
    )

    const selectedNode = useMemo<DingTalkFlowNode | null>(() => {
      if (!selection || selection.type !== 'NODE') return null
      if (selection.groupId && selection.branchId) {
        const group = nodes.find((n) => n.id === selection.groupId)
        const branch = group?.branches?.find((b) => b.id === selection.branchId)
        return branch?.nodes.find((n) => n.id === selection.nodeId) ?? null
      }
      return nodes.find((n) => n.id === selection.nodeId) ?? null
    }, [nodes, selection])

    const selectedBranch = useMemo<DingTalkConditionBranch | null>(() => {
      if (!selection || selection.type !== 'BRANCH') return null
      const group = nodes.find((n) => n.id === selection.groupId)
      return group?.branches?.find((b) => b.id === selection.branchId) ?? null
    }, [nodes, selection])

    useEffect(() => {
      if (selectedNode && selectedNode.kind !== 'CONDITION_GROUP') {
        nodeForm.setFieldsValue(selectedNode)
      } else {
        nodeForm.resetFields()
      }
    }, [selectedNode, nodeForm])

    useEffect(() => {
      if (selectedBranch) {
        branchForm.setFieldsValue(selectedBranch)
      } else {
        branchForm.resetFields()
      }
    }, [selectedBranch, branchForm])

    const updateNodes = (next: DingTalkFlowNode[]) => {
      setNodes(next)
      if (onXmlChange) {
        onXmlChange(compileDingTalkNodesToBpmnXml(next, processKey, processName))
      }
    }

    useImperativeHandle(
      ref,
      () => ({
        exportXml: async () => compileDingTalkNodesToBpmnXml(nodes, processKey, processName),
        importXml: async (xml: string) => {
          const parsed = parseNodesFromBpmnXml(xml)
          setNodes(parsed)
          setSelection(parsed[0] ? { type: 'NODE', nodeId: parsed[0].id } : null)
        },
      }),
      [nodes, processKey, processName],
    )

    const insertTopNode = (index: number, kind: 'APPROVAL' | 'CC' | 'CONDITION_GROUP') => {
      const uid = Date.now().toString(36)
      if (kind === 'CONDITION_GROUP') {
        const groupId = `cond_group_${uid}`
        const b1Id = `branch_gt3_${uid}`
        const b2Id = `branch_le3_${uid}`
        const reviewNode = createApprovalNode(`director_${uid}`, '部门总监复核（超过3天）', 'DEPT_LEADER', 2)
        const condGroup: DingTalkFlowNode = {
          ...createApprovalNode(groupId, '请假天数条件分流'),
          kind: 'CONDITION_GROUP',
          branches: [
            {
              id: b1Id,
              name: '条件 1（超过 3 个工作日）',
              field: 'workingDays',
              operator: '>',
              value: '3',
              isDefault: false,
              nodes: [reviewNode],
            },
            {
              id: b2Id,
              name: '条件 2（3 个工作日及以内）',
              field: 'workingDays',
              operator: '<=',
              value: '3',
              isDefault: true,
              nodes: [],
            },
          ],
        }
        const next = [...nodes.slice(0, index), condGroup, ...nodes.slice(index)]
        updateNodes(next)
        setSelection({ type: 'BRANCH', groupId, branchId: b1Id })
        return
      }

      const id = `${kind === 'CC' ? 'cc' : 'approval'}_${uid}`
      const newNode: DingTalkFlowNode = {
        ...createApprovalNode(id, kind === 'CC' ? '抄送人' : '审批人', 'POSITION_HOLDERS', 1),
        kind,
      }
      const next = [...nodes.slice(0, index), newNode, ...nodes.slice(index)]
      updateNodes(next)
      setSelection({ type: 'NODE', nodeId: id })
    }

    const insertBranchNode = (groupId: string, branchId: string, index: number, kind: 'APPROVAL' | 'CC') => {
      const id = `${kind === 'CC' ? 'cc' : 'approval'}_${Date.now().toString(36)}`
      const newNode: DingTalkFlowNode = {
        ...createApprovalNode(id, kind === 'CC' ? '抄送人' : '审批人', 'POSITION_HOLDERS', 1),
        kind,
      }
      const next = nodes.map((g) => {
        if (g.id !== groupId || !g.branches) return g
        return {
          ...g,
          branches: g.branches.map((b) =>
            b.id === branchId ? { ...b, nodes: [...b.nodes.slice(0, index), newNode, ...b.nodes.slice(index)] } : b,
          ),
        }
      })
      updateNodes(next)
      setSelection({ type: 'NODE', nodeId: id, groupId, branchId })
    }

    const addBranchToGroup = (groupId: string) => {
      const bId = `branch_${Date.now().toString(36)}`
      const next = nodes.map((g) => {
        if (g.id !== groupId || !g.branches) return g
        const newBranch: DingTalkConditionBranch = {
          id: bId,
          name: `条件 ${g.branches.length + 1}`,
          field: 'workingDays',
          operator: '>',
          value: '5',
          isDefault: false,
          nodes: [],
        }
        return { ...g, branches: [...g.branches, newBranch] }
      })
      updateNodes(next)
      setSelection({ type: 'BRANCH', groupId, branchId: bId })
    }

    const removeBranch = (groupId: string, branchId: string) => {
      const next = nodes
        .map((g) => {
          if (g.id !== groupId || !g.branches) return g
          const remaining = g.branches.filter((b) => b.id !== branchId)
          if (remaining.length < 2) return null
          return { ...g, branches: remaining }
        })
        .filter((g): g is DingTalkFlowNode => g !== null)
      updateNodes(next)
      setSelection(null)
    }

    const removeNode = (nodeId: string, groupId?: string, branchId?: string) => {
      if (groupId && branchId) {
        const next = nodes.map((g) => {
          if (g.id !== groupId || !g.branches) return g
          return {
            ...g,
            branches: g.branches.map((b) =>
              b.id === branchId ? { ...b, nodes: b.nodes.filter((n) => n.id !== nodeId) } : b,
            ),
          }
        })
        updateNodes(next)
        if (selection?.type === 'NODE' && selection.nodeId === nodeId) setSelection(null)
        return
      }
      const next = nodes.filter((n) => n.id !== nodeId)
      updateNodes(next)
      if (selection?.type === 'NODE' && selection.nodeId === nodeId) setSelection(null)
    }

    const handleNodeFormChange = (_changed: Partial<DingTalkFlowNode>, allValues: DingTalkFlowNode) => {
      if (!selection || selection.type !== 'NODE') return
      if (selection.groupId && selection.branchId) {
        const next = nodes.map((g) => {
          if (g.id !== selection.groupId || !g.branches) return g
          return {
            ...g,
            branches: g.branches.map((b) =>
              b.id === selection.branchId
                ? {
                    ...b,
                    nodes: b.nodes.map((n) =>
                      n.id === selection.nodeId ? { ...n, ...allValues, id: n.id, kind: n.kind } : n,
                    ),
                  }
                : b,
            ),
          }
        })
        updateNodes(next)
        return
      }
      const next = nodes.map((n) =>
        n.id === selection.nodeId ? { ...n, ...allValues, id: n.id, kind: n.kind } : n,
      )
      updateNodes(next)
    }

    const handleBranchFormChange = (_changed: Partial<DingTalkConditionBranch>, allValues: DingTalkConditionBranch) => {
      if (!selection || selection.type !== 'BRANCH') return
      const next = nodes.map((g) => {
        if (g.id !== selection.groupId || !g.branches) return g
        return {
          ...g,
          branches: g.branches.map((b) =>
            b.id === selection.branchId ? { ...b, ...allValues, id: b.id, nodes: b.nodes } : b,
          ),
        }
      })
      updateNodes(next)
    }

    const describeNodeTarget = (node: DingTalkFlowNode): string => {
      if (node.kind === 'CC') {
        if (node.ccUserIds.length === 0) return '请选择抄送成员'
        return `抄送：${node.ccUserIds.map((id) => userMap.get(id) ?? id).join('、')}`
      }
      if (node.assigneeStrategy === 'DEPT_LEADER') {
        return `直属第 ${node.deptLevel} 级主管${node.escalateIfMissing ? '（为空顺延上级）' : ''}`
      }
      if (node.assigneeStrategy === 'POSITION_HOLDERS') {
        if (node.positionIds.length === 0) return '请选择审批岗位'
        return `岗位：${node.positionIds.map((id) => positionMap.get(id) ?? id).join('、')}`
      }
      if (node.assigneeStrategy === 'ROLE_MEMBERS') {
        if (node.roleIds.length === 0) return '请选择审批角色'
        return `角色：${node.roleIds.map((id) => roleMap.get(id) ?? id).join('、')}`
      }
      if (node.assigneeStrategy === 'SPECIFIC_USERS') {
        if (node.userIds.length === 0) return '请选择指定审批人'
        return `指定人：${node.userIds.map((id) => userMap.get(id) ?? id).join('、')}`
      }
      return '当前团队负责人审批'
    }

    const renderAddButton = (
      onAddApproval: () => void,
      onAddCc: () => void,
      onAddCondition?: () => void,
    ) => (
      <div className="flex flex-col items-center">
        <div className="h-4 w-0.5 bg-slate-300" />
        <Popover
          trigger="click"
          placement="right"
          content={
            <Space>
              <Button
                type="primary"
                size="small"
                icon={<UserOutlined />}
                style={{ backgroundColor: '#f97316', borderColor: '#f97316' }}
                onClick={onAddApproval}
              >
                审批人
              </Button>
              <Button type="primary" size="small" icon={<SendOutlined />} onClick={onAddCc}>
                抄送人
              </Button>
              {onAddCondition && (
                <Button
                  type="primary"
                  size="small"
                  icon={<BranchesOutlined />}
                  style={{ backgroundColor: '#10b981', borderColor: '#10b981' }}
                  onClick={onAddCondition}
                >
                  条件分支
                </Button>
              )}
            </Space>
          }
        >
          <Button type="primary" shape="circle" size="small" icon={<PlusOutlined />} aria-label="添加节点" />
        </Popover>
        <div className="h-4 w-0.5 bg-slate-300" />
      </div>
    )

    const renderTaskCard = (node: DingTalkFlowNode, groupId?: string, branchId?: string) => {
      const isSelected = selection?.type === 'NODE' && selection.nodeId === node.id
      const headerBg = node.kind === 'CC' ? 'bg-sky-500' : 'bg-orange-500'
      return (
        <div
          role="button"
          tabIndex={0}
          onClick={() => setSelection({ type: 'NODE', nodeId: node.id, groupId, branchId })}
          onKeyDown={(e) => {
            if (e.key === 'Enter' || e.key === ' ') {
              setSelection({ type: 'NODE', nodeId: node.id, groupId, branchId })
            }
          }}
          className={`w-64 cursor-pointer overflow-hidden rounded-xl bg-white transition ${
            isSelected
              ? 'border-2 border-blue-500 shadow-md ring-2 ring-blue-100'
              : 'border border-slate-200 shadow-sm hover:border-blue-300'
          }`}
        >
          <div className={`flex items-center justify-between px-3 py-2 text-sm font-medium text-white ${headerBg}`}>
            <Space size={6}>
              {node.kind === 'CC' ? <SendOutlined /> : <UserOutlined />}
              <span>{node.name}</span>
            </Space>
            <CloseOutlined
              className="cursor-pointer opacity-80 hover:opacity-100"
              onClick={(e) => {
                e.stopPropagation()
                removeNode(node.id, groupId, branchId)
              }}
            />
          </div>
          <div className="space-y-1.5 px-3 py-2.5">
            <div className="text-xs text-slate-700">{describeNodeTarget(node)}</div>
            {node.kind === 'APPROVAL' && (
              <Space size={4} wrap>
                <Tag color={STRATEGY_META[node.assigneeStrategy]?.color ?? 'default'}>
                  {STRATEGY_META[node.assigneeStrategy]?.label ?? node.assigneeStrategy}
                </Tag>
                <Tag>{APPROVAL_MODE_LABELS[node.approvalMode]?.split('（')[0]}</Tag>
              </Space>
            )}
          </div>
        </div>
      )
    }

    const watchedStrategy = Form.useWatch('assigneeStrategy', nodeForm)
    const watchedMode = Form.useWatch('approvalMode', nodeForm)
    const watchedEmptyPolicy = Form.useWatch('emptyAssigneePolicy', nodeForm)
    const watchedBranchField = Form.useWatch('field', branchForm)
    const watchedBranchDefault = Form.useWatch('isDefault', branchForm)

    return (
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12" style={{ minHeight: '72vh' }}>
        {/* 左侧钉钉风格纵向流程画布（含多路条件分支） */}
        <div className="flex flex-col items-center overflow-auto rounded-xl border border-slate-200 bg-slate-50 px-6 py-8 lg:col-span-7">
          <div className="w-64 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
            <div className="flex items-center gap-2 bg-slate-600 px-3 py-2 text-sm font-medium text-white">
              <TeamOutlined />
              <span>发起人</span>
            </div>
            <div className="px-3 py-2.5 text-xs text-slate-600">所有员工 / 业务申请人</div>
          </div>

          {renderAddButton(
            () => insertTopNode(0, 'APPROVAL'),
            () => insertTopNode(0, 'CC'),
            () => insertTopNode(0, 'CONDITION_GROUP'),
          )}

          {nodes.map((node, idx) => (
            <div key={node.id} className="flex flex-col items-center">
              {node.kind === 'CONDITION_GROUP' && node.branches ? (
                <div className="flex flex-col items-center">
                  <Button
                    size="small"
                    shape="round"
                    icon={<BranchesOutlined />}
                    className="mb-3 border-emerald-500 text-emerald-600"
                    onClick={() => addBranchToGroup(node.id)}
                  >
                    添加条件分支
                  </Button>
                  <div className="flex items-start justify-center gap-6 border-y-2 border-slate-300 px-4 py-4">
                    {node.branches.map((branch, bIdx) => {
                      const isBranchSelected =
                        selection?.type === 'BRANCH' &&
                        selection.groupId === node.id &&
                        selection.branchId === branch.id
                      return (
                        <div key={branch.id} className="flex flex-col items-center">
                          {/* 条件卡片（绿色钉钉风） */}
                          <div
                            role="button"
                            tabIndex={0}
                            onClick={() =>
                              setSelection({ type: 'BRANCH', groupId: node.id, branchId: branch.id })
                            }
                            onKeyDown={(e) => {
                              if (e.key === 'Enter' || e.key === ' ') {
                                setSelection({ type: 'BRANCH', groupId: node.id, branchId: branch.id })
                              }
                            }}
                            className={`w-64 cursor-pointer overflow-hidden rounded-xl bg-white transition ${
                              isBranchSelected
                                ? 'border-2 border-emerald-500 shadow-md ring-2 ring-emerald-100'
                                : 'border border-emerald-200 shadow-sm hover:border-emerald-400'
                            }`}
                          >
                            <div className="flex items-center justify-between bg-emerald-500 px-3 py-1.5 text-xs font-medium text-white">
                              <Space size={6}>
                                <BranchesOutlined />
                                <span>{branch.name}</span>
                              </Space>
                              <Space size={6}>
                                <span className="opacity-85">优先级 {bIdx + 1}</span>
                                <CloseOutlined
                                  className="cursor-pointer opacity-80 hover:opacity-100"
                                  onClick={(e) => {
                                    e.stopPropagation()
                                    removeBranch(node.id, branch.id)
                                  }}
                                />
                              </Space>
                            </div>
                            <div className="px-3 py-2.5 text-xs font-medium text-emerald-700">
                              {formatConditionSummary(branch)}
                            </div>
                          </div>

                          {renderAddButton(
                            () => insertBranchNode(node.id, branch.id, 0, 'APPROVAL'),
                            () => insertBranchNode(node.id, branch.id, 0, 'CC'),
                          )}

                          {branch.nodes.map((bNode, bnIdx) => (
                            <div key={bNode.id} className="flex flex-col items-center">
                              {renderTaskCard(bNode, node.id, branch.id)}
                              {renderAddButton(
                                () => insertBranchNode(node.id, branch.id, bnIdx + 1, 'APPROVAL'),
                                () => insertBranchNode(node.id, branch.id, bnIdx + 1, 'CC'),
                              )}
                            </div>
                          ))}

                          {branch.nodes.length === 0 && (
                            <Text type="secondary" className="text-xs">
                              直接进入汇聚 / 结束
                            </Text>
                          )}
                        </div>
                      )
                    })}
                  </div>
                </div>
              ) : (
                renderTaskCard(node)
              )}

              {renderAddButton(
                () => insertTopNode(idx + 1, 'APPROVAL'),
                () => insertTopNode(idx + 1, 'CC'),
                () => insertTopNode(idx + 1, 'CONDITION_GROUP'),
              )}
            </div>
          ))}

          <div className="flex flex-col items-center">
            <div className="h-3 w-3 rounded-full bg-slate-400" />
            <Text type="secondary" className="mt-1 text-xs">
              流程结束
            </Text>
          </div>
        </div>

        {/* 右侧属性配置面板：支持审批节点 / 抄送节点 / 条件分支 */}
        <Card
          className="rounded-xl lg:col-span-5"
          title={
            selectedBranch
              ? `条件分支设置：${selectedBranch.name}`
              : selectedNode && selectedNode.kind !== 'CONDITION_GROUP'
                ? `节点设置：${selectedNode.name}（${selectedNode.kind === 'CC' ? '抄送节点' : '审批节点'}）`
                : '点击左侧节点或条件卡片进行配置'
          }
        >
          {selectedBranch ? (
            <Form<DingTalkConditionBranch>
              form={branchForm}
              layout="vertical"
              onValuesChange={handleBranchFormChange}
            >
              <Form.Item name="name" label="条件分支名称" rules={[{ required: true }]}>
                <Input placeholder="例如：请假超过 3 个工作日" />
              </Form.Item>
              <Form.Item name="isDefault" label="设为默认分支（其他条件不满足时进入）" valuePropName="checked">
                <Switch />
              </Form.Item>
              {!watchedBranchDefault && (
                <>
                  <Form.Item name="field" label="条件字段">
                    <Select
                      options={Object.entries(CONDITION_FIELD_LABELS).map(([value, label]) => ({
                        value,
                        label,
                      }))}
                    />
                  </Form.Item>
                  {watchedBranchField === 'custom' ? (
                    <Form.Item name="customExpression" label="Flowable JUEL 表达式">
                      <Input placeholder="${workingDays > 3}" />
                    </Form.Item>
                  ) : (
                    <Space className="w-full" align="start">
                      <Form.Item name="operator" label="比较关系" style={{ width: 140 }}>
                        <Select
                          options={[
                            { value: '>', label: '大于 (>)' },
                            { value: '>=', label: '大于等于 (>=)' },
                            { value: '<=', label: '小于等于 (<=)' },
                            { value: '<', label: '小于 (<)' },
                            { value: '==', label: '等于 (==)' },
                            { value: '!=', label: '不等于 (!=)' },
                          ]}
                        />
                      </Form.Item>
                      <Form.Item name="value" label="比较阈值" style={{ width: 180 }}>
                        {watchedBranchField === 'leaveType' ? (
                          <Select
                            options={[
                              { value: 'ANNUAL', label: '年假 (ANNUAL)' },
                              { value: 'SICK', label: '病假 (SICK)' },
                              { value: 'PERSONAL', label: '事假 (PERSONAL)' },
                              { value: 'COMPENSATORY', label: '调休 (COMPENSATORY)' },
                            ]}
                          />
                        ) : (
                          <Input placeholder="例如：3" />
                        )}
                      </Form.Item>
                    </Space>
                  )}
                  <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-600">
                    编译后 BPMN 条件表达式：<code>{buildConditionExpression(selectedBranch)}</code>
                  </div>
                </>
              )}
            </Form>
          ) : selectedNode && selectedNode.kind !== 'CONDITION_GROUP' ? (
            <Form<DingTalkFlowNode>
              form={nodeForm}
              layout="vertical"
              onValuesChange={handleNodeFormChange}
            >
              <Form.Item name="name" label="节点名称" rules={[{ required: true }]}>
                <Input placeholder="例如：部门主管审批 / HR岗位复核 / 财务角色审批" />
              </Form.Item>

              {selectedNode.kind === 'CC' ? (
                <Form.Item name="ccUserIds" label="指定抄送成员">
                  <Select
                    mode="multiple"
                    allowClear
                    showSearch
                    optionFilterProp="label"
                    placeholder="选择需要抄送知会的成员"
                    options={users.map((u) => ({
                      value: String(u.userId),
                      label: `${u.realName || u.username || u.email || u.userId} (${u.userId})`,
                    }))}
                  />
                </Form.Item>
              ) : (
                <>
                  <Form.Item name="assigneeStrategy" label="审批人设置（钉钉式多维选人）">
                    <Radio.Group optionType="button" buttonStyle="solid" className="flex flex-wrap gap-1">
                      <Radio.Button value="DEPT_LEADER">直属主管</Radio.Button>
                      <Radio.Button value="POSITION_HOLDERS">指定岗位</Radio.Button>
                      <Radio.Button value="ROLE_MEMBERS">指定角色</Radio.Button>
                      <Radio.Button value="SPECIFIC_USERS">指定成员</Radio.Button>
                      <Radio.Button value="TEAM_ADMIN">团队负责人</Radio.Button>
                    </Radio.Group>
                  </Form.Item>

                  {watchedStrategy === 'POSITION_HOLDERS' && (
                    <Form.Item name="positionIds" label="选择审批岗位">
                      <Select
                        mode="multiple"
                        allowClear
                        showSearch
                        optionFilterProp="label"
                        placeholder={positions.length === 0 ? '暂无岗位，可先在组织架构中维护岗位' : '选择一个或多个岗位'}
                        options={positions.map((p) => ({
                          value: String(p.id),
                          label: `${p.name} (${p.code})`,
                        }))}
                      />
                    </Form.Item>
                  )}

                  {watchedStrategy === 'ROLE_MEMBERS' && (
                    <Form.Item name="roleIds" label="选择审批角色">
                      <Select
                        mode="multiple"
                        allowClear
                        showSearch
                        optionFilterProp="label"
                        placeholder="选择一个或多个角色（如部门主管、HR、财务角色）"
                        options={roles.map((r) => ({
                          value: String(r.id),
                          label: `${r.roleName} (${r.roleCode})`,
                        }))}
                      />
                    </Form.Item>
                  )}

                  {watchedStrategy === 'SPECIFIC_USERS' && (
                    <Form.Item name="userIds" label="选择指定审批人">
                      <Select
                        mode="multiple"
                        allowClear
                        showSearch
                        optionFilterProp="label"
                        placeholder="选择一个或多个具体成员"
                        options={users.map((u) => ({
                          value: String(u.userId),
                          label: `${u.realName || u.username || u.email || u.userId} (${u.userId})`,
                        }))}
                      />
                    </Form.Item>
                  )}

                  {watchedStrategy === 'DEPT_LEADER' && (
                    <Space className="w-full" size="large" align="start">
                      <Form.Item name="deptLevel" label="发起人的第几级主管">
                        <InputNumber min={1} max={5} addonBefore="第" addonAfter="级主管" />
                      </Form.Item>
                      <Form.Item name="escalateIfMissing" label="主管为空自动顺延" valuePropName="checked">
                        <Switch />
                      </Form.Item>
                    </Space>
                  )}

                  <Divider className="!my-3" />

                  <Form.Item name="approvalMode" label="多人审批时采用的审批方式">
                    <Radio.Group>
                      <Space direction="vertical">
                        <Radio value="OR_SIGN">或签（一名审批人同意或拒绝即可）</Radio>
                        <Radio value="AND_SIGN">会签（须所有审批人同意）</Radio>
                        <Radio value="QUORUM_COUNT">人数会签（达到指定同意人数即通过）</Radio>
                      </Space>
                    </Radio.Group>
                  </Form.Item>

                  {watchedMode === 'QUORUM_COUNT' && (
                    <Form.Item name="quorumThreshold" label="通过所需最少同意人数">
                      <InputNumber min={1} max={20} />
                    </Form.Item>
                  )}

                  <Form.Item name="emptyAssigneePolicy" label="审批人为空时">
                    <Radio.Group>
                      <Radio value="BLOCK">严格阻断（Fail-Closed）</Radio>
                      <Radio value="FALLBACK_APPROVER">自动转交兜底审批人</Radio>
                    </Radio.Group>
                  </Form.Item>

                  {watchedEmptyPolicy === 'FALLBACK_APPROVER' && (
                    <Form.Item name="fallbackUserIds" label="兜底审批人">
                      <Select
                        mode="multiple"
                        allowClear
                        showSearch
                        optionFilterProp="label"
                        placeholder="选择兜底审批人"
                        options={users.map((u) => ({
                          value: String(u.userId),
                          label: `${u.realName || u.username || u.email || u.userId} (${u.userId})`,
                        }))}
                      />
                    </Form.Item>
                  )}

                  <Divider className="!my-3" />
                  <Space size="large">
                    <Form.Item name="allowReturn" label="允许退回" valuePropName="checked" className="!mb-0">
                      <Switch />
                    </Form.Item>
                    <Form.Item name="allowTransfer" label="允许转办" valuePropName="checked" className="!mb-0">
                      <Switch />
                    </Form.Item>
                    <Form.Item name="allowAddSign" label="允许加签" valuePropName="checked" className="!mb-0">
                      <Switch />
                    </Form.Item>
                  </Space>
                </>
              )}
            </Form>
          ) : (
            <Text type="secondary">
              请点击左侧流程图中的任意审批节点、抄送节点或绿色「条件分支」卡片，或点击「＋」添加审批人/抄送人/条件分支。
            </Text>
          )}
        </Card>
      </div>
    )
  },
)
