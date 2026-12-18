import type { LeaveRequestItem, LeaveRequestStatus, LeaveType } from '@/api/identity/leaveRequests'
import type { WorkflowHighlightData } from '@/types/workflow'

export const LEAVE_TYPE_LABELS: Record<LeaveType, string> = {
  ANNUAL: '年假',
  SICK: '病假',
  PERSONAL: '事假',
  COMPENSATORY: '调休',
}

export const LEAVE_STATUS_META: Record<LeaveRequestStatus, { label: string; color: string }> = {
  PENDING_APPROVAL: { label: '审批中', color: 'processing' },
  APPROVED: { label: '已通过', color: 'success' },
  REJECTED: { label: '已驳回', color: 'error' },
  CANCELLED: { label: '已撤销', color: 'default' },
}

export const LEAVE_BPMN_CONDITIONAL_XML = `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
             xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
             xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
             targetNamespace="http://iam.ivera.cc/workflow">
  <process id="leave_approval_conditional" name="员工请假条件审批流程" isExecutable="true">
    <startEvent id="StartEvent_Leave" name="员工提交请假单"/>
    <sequenceFlow id="Flow_Start_Sup" sourceRef="StartEvent_Leave" targetRef="Task_Supervisor"/>
    <userTask id="Task_Supervisor" name="直属主管审批"/>
    <sequenceFlow id="Flow_Sup_Split" sourceRef="Task_Supervisor" targetRef="Gateway_Split"/>
    <exclusiveGateway id="Gateway_Split" name="请假天数条件分流"/>
    <sequenceFlow id="Flow_Gt3" name="超过 3 个工作日 (>3天)" sourceRef="Gateway_Split" targetRef="Task_Director">
      <conditionExpression xsi:type="tFormalExpression">\${workingDays &gt; 3}</conditionExpression>
    </sequenceFlow>
    <userTask id="Task_Director" name="部门总监复核（超过3天）"/>
    <sequenceFlow id="Flow_Dir_Merge" sourceRef="Task_Director" targetRef="Gateway_Merge"/>
    <sequenceFlow id="Flow_Le3" name="3 个工作日及以内 (<=3天)" sourceRef="Gateway_Split" targetRef="Gateway_Merge">
      <conditionExpression xsi:type="tFormalExpression">\${workingDays &lt;= 3}</conditionExpression>
    </sequenceFlow>
    <exclusiveGateway id="Gateway_Merge" name="汇聚"/>
    <sequenceFlow id="Flow_Merge_End" sourceRef="Gateway_Merge" targetRef="EndEvent_Leave"/>
    <endEvent id="EndEvent_Leave" name="审批完成"/>
  </process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_conditional">
    <bpmndi:BPMNPlane id="BPMNPlane_conditional" bpmnElement="leave_approval_conditional">
      <bpmndi:BPMNShape id="Shape_Start" bpmnElement="StartEvent_Leave"><dc:Bounds x="50" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Supervisor" bpmnElement="Task_Supervisor"><dc:Bounds x="150" y="140" width="130" height="80"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Split" bpmnElement="Gateway_Split" isMarkerVisible="true"><dc:Bounds x="340" y="155" width="50" height="50"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Director" bpmnElement="Task_Director"><dc:Bounds x="470" y="50" width="160" height="80"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_Merge" bpmnElement="Gateway_Merge" isMarkerVisible="true"><dc:Bounds x="700" y="155" width="50" height="50"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Shape_End" bpmnElement="EndEvent_Leave"><dc:Bounds x="810" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="Edge_1" bpmnElement="Flow_Start_Sup"><di:waypoint x="86" y="180"/><di:waypoint x="150" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_2" bpmnElement="Flow_Sup_Split"><di:waypoint x="280" y="180"/><di:waypoint x="340" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Gt3" bpmnElement="Flow_Gt3"><di:waypoint x="365" y="155"/><di:waypoint x="365" y="90"/><di:waypoint x="470" y="90"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Dir_Merge" bpmnElement="Flow_Dir_Merge"><di:waypoint x="630" y="90"/><di:waypoint x="725" y="90"/><di:waypoint x="725" y="155"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_Le3" bpmnElement="Flow_Le3"><di:waypoint x="390" y="180"/><di:waypoint x="700" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Edge_End" bpmnElement="Flow_Merge_End"><di:waypoint x="750" y="180"/><di:waypoint x="810" y="180"/></bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</definitions>`

export function getLeaveBpmnXml(): string {
  return LEAVE_BPMN_CONDITIONAL_XML
}

export function buildLeaveBpmnHighlight(record: LeaveRequestItem): WorkflowHighlightData {
  const overThreeDays = record.workingDays > 3
  if (record.status === 'APPROVED') {
    return {
      completedActivityIds: overThreeDays
        ? ['StartEvent_Leave', 'Task_Supervisor', 'Gateway_Split', 'Task_Director', 'Gateway_Merge', 'EndEvent_Leave']
        : ['StartEvent_Leave', 'Task_Supervisor', 'Gateway_Split', 'Gateway_Merge', 'EndEvent_Leave'],
      completedFlowIds: overThreeDays
        ? ['Flow_Start_Sup', 'Flow_Sup_Split', 'Flow_Gt3', 'Flow_Dir_Merge', 'Flow_Merge_End']
        : ['Flow_Start_Sup', 'Flow_Sup_Split', 'Flow_Le3', 'Flow_Merge_End'],
      activeActivityIds: [],
      rejectedActivityIds: [],
    }
  }
  if (record.status === 'REJECTED') {
    return {
      completedActivityIds: ['StartEvent_Leave'],
      completedFlowIds: ['Flow_Start_Sup'],
      activeActivityIds: [],
      rejectedActivityIds: ['Task_Supervisor'],
    }
  }
  if (record.status === 'PENDING_APPROVAL') {
    return {
      completedActivityIds: ['StartEvent_Leave'],
      completedFlowIds: ['Flow_Start_Sup'],
      activeActivityIds: ['Task_Supervisor'],
      rejectedActivityIds: [],
    }
  }
  return {
    completedActivityIds: [],
    completedFlowIds: [],
    activeActivityIds: [],
    rejectedActivityIds: [],
  }
}
