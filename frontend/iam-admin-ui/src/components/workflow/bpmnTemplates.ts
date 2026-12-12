export interface BpmnTemplatePreset {
  key: string
  name: string
  description: string
  buildXml: (processId: string, processName: string) => string
}

export const BPMN_TEMPLATE_PRESETS: BpmnTemplatePreset[] = [
  {
    key: 'multi-stage-conditional',
    name: '直属主管 → 条件分支 → 安全委员会会签 + 抄送',
    description: '适用于角色/资源权限审批：先经直属主管（部门负责人 L1），若时长 > 168h 自动进入安全官 2-of-3 会签，最后抄送审计官',
    buildXml: (processId, processName) => `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
                  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
                  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
                  xmlns:flowable="http://flowable.org/bpmn"
                  xmlns:iam="https://cpc-lib.github.io/iam/schema/bpmn"
                  id="Definitions_${processId}"
                  targetNamespace="https://cpc-lib.github.io/iam/workflow">
  <bpmn:process id="${processId}" name="${processName}" isExecutable="true">
    <bpmn:startEvent id="startEvent" name="发起申请"/>
    <bpmn:userTask id="deptLeaderTask" name="直属主管审批"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="OR_SIGN"
        iam:quorumThreshold="1"
        iam:assigneeStrategy="DEPT_LEADER"
        iam:assigneeConfig="{&quot;deptLevel&quot;:1,&quot;escalateIfMissing&quot;:true}"
        iam:emptyAssigneePolicy="BLOCK"
        iam:allowReturn="true"
        iam:allowTransfer="true"
        iam:allowAddSign="true">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>
    <bpmn:exclusiveGateway id="durationGateway" name="时长风险分流"/>
    <bpmn:userTask id="securityCountersign" name="安全委员会会签(2/3)"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="QUORUM_COUNT"
        iam:quorumThreshold="2"
        iam:assigneeStrategy="ROLE_MEMBERS"
        iam:assigneeConfig="{&quot;roleIds&quot;:[]}"
        iam:emptyAssigneePolicy="BLOCK"
        iam:allowReturn="true"
        iam:allowTransfer="true"
        iam:allowAddSign="true">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>
    <bpmn:serviceTask id="ccAuditNode" name="抄送安全审计"
        flowable:delegateExpression="\${iamCcDelegate}"
        iam:nodeType="CC"
        iam:ccConfig="{&quot;userIds&quot;:[]}"/>
    <bpmn:endEvent id="endEvent" name="审批完成"/>
    <bpmn:sequenceFlow id="flow_start_leader" sourceRef="startEvent" targetRef="deptLeaderTask"/>
    <bpmn:sequenceFlow id="flow_leader_gw" sourceRef="deptLeaderTask" targetRef="durationGateway"/>
    <bpmn:sequenceFlow id="flow_high_risk" name="高风险(&gt;168h)" sourceRef="durationGateway" targetRef="securityCountersign">
      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">\${durationHours &gt; 168}</bpmn:conditionExpression>
    </bpmn:sequenceFlow>
    <bpmn:sequenceFlow id="flow_normal" name="常规(&lt;=168h)" sourceRef="durationGateway" targetRef="ccAuditNode">
      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">\${durationHours &lt;= 168}</bpmn:conditionExpression>
    </bpmn:sequenceFlow>
    <bpmn:sequenceFlow id="flow_sec_cc" sourceRef="securityCountersign" targetRef="ccAuditNode"/>
    <bpmn:sequenceFlow id="flow_cc_end" sourceRef="ccAuditNode" targetRef="endEvent"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${processId}">
    <bpmndi:BPMNPlane id="BPMNPlane_${processId}" bpmnElement="${processId}">
      <bpmndi:BPMNShape id="shape_start" bpmnElement="startEvent">
        <dc:Bounds x="100" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="shape_deptLeader" bpmnElement="deptLeaderTask">
        <dc:Bounds x="200" y="160" width="120" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="shape_gw" bpmnElement="durationGateway" isMarkerVisible="true">
        <dc:Bounds x="380" y="175" width="50" height="50"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="shape_sec" bpmnElement="securityCountersign">
        <dc:Bounds x="490" y="80" width="140" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="shape_cc" bpmnElement="ccAuditNode">
        <dc:Bounds x="690" y="160" width="120" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="shape_end" bpmnElement="endEvent">
        <dc:Bounds x="870" y="182" width="36" height="36"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="edge_1" bpmnElement="flow_start_leader">
        <di:waypoint x="136" y="200"/><di:waypoint x="200" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="edge_2" bpmnElement="flow_leader_gw">
        <di:waypoint x="320" y="200"/><di:waypoint x="380" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="edge_3" bpmnElement="flow_high_risk">
        <di:waypoint x="405" y="175"/><di:waypoint x="405" y="120"/><di:waypoint x="490" y="120"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="edge_4" bpmnElement="flow_normal">
        <di:waypoint x="430" y="200"/><di:waypoint x="690" y="200"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="edge_5" bpmnElement="flow_sec_cc">
        <di:waypoint x="630" y="120"/><di:waypoint x="750" y="120"/><di:waypoint x="750" y="160"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="edge_6" bpmnElement="flow_cc_end">
        <di:waypoint x="810" y="200"/><di:waypoint x="870" y="200"/>
      </bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`,
  },
  {
    key: 'two-level-leader-serial',
    name: '二级部门负责人逐级串行审批',
    description: '直属部门负责人（L1）→ 上级部门负责人（L2）顺序审批，支持退回上一级、转办与加签',
    buildXml: (processId, processName) => `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
                  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
                  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
                  xmlns:flowable="http://flowable.org/bpmn"
                  xmlns:iam="https://cpc-lib.github.io/iam/schema/bpmn"
                  id="Definitions_${processId}"
                  targetNamespace="https://cpc-lib.github.io/iam/workflow">
  <bpmn:process id="${processId}" name="${processName}" isExecutable="true">
    <bpmn:startEvent id="startEvent" name="发起申请"/>
    <bpmn:userTask id="l1Leader" name="一级主管审批"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="OR_SIGN"
        iam:quorumThreshold="1"
        iam:assigneeStrategy="DEPT_LEADER"
        iam:assigneeConfig="{&quot;deptLevel&quot;:1}"
        iam:emptyAssigneePolicy="BLOCK"
        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>
    <bpmn:userTask id="l2Leader" name="二级主管审批"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="OR_SIGN"
        iam:quorumThreshold="1"
        iam:assigneeStrategy="DEPT_LEADER"
        iam:assigneeConfig="{&quot;deptLevel&quot;:2}"
        iam:emptyAssigneePolicy="BLOCK"
        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>
    <bpmn:endEvent id="endEvent" name="审批通过"/>
    <bpmn:sequenceFlow id="f1" sourceRef="startEvent" targetRef="l1Leader"/>
    <bpmn:sequenceFlow id="f2" sourceRef="l1Leader" targetRef="l2Leader"/>
    <bpmn:sequenceFlow id="f3" sourceRef="l2Leader" targetRef="endEvent"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${processId}">
    <bpmndi:BPMNPlane id="BPMNPlane_${processId}" bpmnElement="${processId}">
      <bpmndi:BPMNShape id="s1" bpmnElement="startEvent"><dc:Bounds x="100" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="s2" bpmnElement="l1Leader"><dc:Bounds x="200" y="140" width="120" height="80"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="s3" bpmnElement="l2Leader"><dc:Bounds x="390" y="140" width="120" height="80"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="s4" bpmnElement="endEvent"><dc:Bounds x="580" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="e1" bpmnElement="f1"><di:waypoint x="136" y="180"/><di:waypoint x="200" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="e2" bpmnElement="f2"><di:waypoint x="320" y="180"/><di:waypoint x="390" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="e3" bpmnElement="f3"><di:waypoint x="510" y="180"/><di:waypoint x="580" y="180"/></bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`,
  },
  {
    key: 'all-approve-countersign',
    name: '高危权限全票会签（AND）模板',
    description: '适用于生产管理员等高危角色：所有指定审批人必须全部同意方可通过，任一人驳回即终止',
    buildXml: (processId, processName) => `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
                  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
                  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
                  xmlns:flowable="http://flowable.org/bpmn"
                  xmlns:iam="https://cpc-lib.github.io/iam/schema/bpmn"
                  id="Definitions_${processId}"
                  targetNamespace="https://cpc-lib.github.io/iam/workflow">
  <bpmn:process id="${processId}" name="${processName}" isExecutable="true">
    <bpmn:startEvent id="startEvent" name="发起申请"/>
    <bpmn:userTask id="allCountersign" name="高危权限全票会签"
        flowable:assignee="\${nodeAssignee}"
        iam:nodeType="APPROVAL"
        iam:approvalMode="AND_SIGN"
        iam:quorumThreshold="1"
        iam:assigneeStrategy="SPECIFIC_USERS"
        iam:assigneeConfig="{&quot;userIds&quot;:[]}"
        iam:emptyAssigneePolicy="BLOCK"
        iam:allowReturn="false" iam:allowTransfer="true" iam:allowAddSign="true">
      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
          flowable:collection="\${iamAssigneeResolver.resolve(execution)}"
          flowable:elementVariable="nodeAssignee">
        <bpmn:completionCondition>\${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
      </bpmn:multiInstanceLoopCharacteristics>
    </bpmn:userTask>
    <bpmn:endEvent id="endEvent" name="审批完成"/>
    <bpmn:sequenceFlow id="f1" sourceRef="startEvent" targetRef="allCountersign"/>
    <bpmn:sequenceFlow id="f2" sourceRef="allCountersign" targetRef="endEvent"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${processId}">
    <bpmndi:BPMNPlane id="BPMNPlane_${processId}" bpmnElement="${processId}">
      <bpmndi:BPMNShape id="s1" bpmnElement="startEvent"><dc:Bounds x="120" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="s2" bpmnElement="allCountersign"><dc:Bounds x="230" y="140" width="150" height="80"/></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="s3" bpmnElement="endEvent"><dc:Bounds x="460" y="162" width="36" height="36"/></bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="e1" bpmnElement="f1"><di:waypoint x="156" y="180"/><di:waypoint x="230" y="180"/></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="e2" bpmnElement="f2"><di:waypoint x="380" y="180"/><di:waypoint x="460" y="180"/></bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`,
  },
]
