package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import com.enterprise.iam.workflow.domain.model.AddSignMode;
import com.enterprise.iam.workflow.domain.model.ReturnTargetType;
import com.enterprise.iam.workflow.domain.model.WorkflowCcRecord;
import com.enterprise.iam.workflow.domain.service.CountersignDecisionEvaluator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FlowableEngineAdapterIntegrationTest {

    private static ProcessEngine processEngine;
    private static FlowableEngineAdapter adapter;
    private static List<WorkflowCcRecord> ccRecords;

    @BeforeAll
    static void setUpEngine() {
        ccRecords = new ArrayList<>();
        IdentityDirectoryClientPort identityClient = mock(IdentityDirectoryClientPort.class);
        OrganizationLeaderClientPort orgClient = mock(OrganizationLeaderClientPort.class);
        when(orgClient.getLeaderChain(anyLong(), anyLong(), anyInt())).thenReturn(List.of(
                new OrganizationLeaderClientPort.LeaderChainNode(1, 300L, "pay", "Pay Team", 2001L),
                new OrganizationLeaderClientPort.LeaderChainNode(2, 200L, "rd", "R&D", 2002L)));

        WorkflowInstanceExtRepository extRepo = mock(WorkflowInstanceExtRepository.class);
        when(extRepo.findByProcessInstanceId(anyLong(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(Optional.empty());
        WorkflowActionLogRepository logRepo = mock(WorkflowActionLogRepository.class);
        WorkflowCcRepository ccRepo = new WorkflowCcRepository() {
            @Override
            public void save(WorkflowCcRecord record) {
                ccRecords.add(record);
            }

            @Override
            public List<WorkflowCcRecord> findByUser(long tenantId, long ccUserId, String readStatus) {
                return ccRecords;
            }

            @Override
            public boolean markRead(long tenantId, long id, long ccUserId, Instant readAt) {
                return true;
            }
        };

        StandaloneInMemProcessEngineConfiguration cfg = new StandaloneInMemProcessEngineConfiguration();
        cfg.setJdbcUrl("jdbc:h2:mem:flowable_test_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        cfg.setDatabaseSchemaUpdate("true");
        cfg.setHistory("full");
        Map<Object, Object> beans = new HashMap<>();
        cfg.setBeans(beans);
        processEngine = cfg.buildProcessEngine();

        ObjectMapper objectMapper = new ObjectMapper();
        AtomicLong idGen = new AtomicLong(1000L);
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

        FlowableAssigneeResolverBean resolverBean = new FlowableAssigneeResolverBean(
                processEngine.getRepositoryService(), identityClient, orgClient, objectMapper);
        FlowableCountersignBean countersignBean = new FlowableCountersignBean(
                processEngine.getRepositoryService(), new CountersignDecisionEvaluator());
        FlowableCcDelegate ccDelegate = new FlowableCcDelegate(
                processEngine.getRepositoryService(), resolverBean, ccRepo, logRepo, idGen::incrementAndGet, clock);

        beans.put("iamAssigneeResolver", resolverBean);
        beans.put("iamCountersign", countersignBean);
        beans.put("iamCcDelegate", ccDelegate);

        adapter = new FlowableEngineAdapter(
                processEngine.getRepositoryService(),
                processEngine.getRuntimeService(),
                processEngine.getTaskService(),
                processEngine.getHistoryService(),
                processEngine.getManagementService(),
                extRepo,
                ccDelegate);
    }

    @AfterAll
    static void tearDown() {
        if (processEngine != null) {
            processEngine.close();
        }
    }

    @Test
    void runsFullMultiStageDeptLeaderCountersignReturnTransferAddSignAndCc() {
        String bpmnXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:flowable="http://flowable.org/bpmn"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="multi_stage_full" name="多级审批测试流" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:userTask id="leaderApproval" name="直属主管审批"
                        flowable:assignee="${nodeAssignee}"
                        iam:approvalMode="OR_SIGN"
                        iam:assigneeStrategy="DEPT_LEADER"
                        iam:assigneeConfig="{&quot;deptLevel&quot;:1}"
                        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true">
                      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
                          flowable:collection="${iamAssigneeResolver.resolve(execution)}"
                          flowable:elementVariable="nodeAssignee">
                        <bpmn:completionCondition>${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
                      </bpmn:multiInstanceLoopCharacteristics>
                    </bpmn:userTask>
                    <bpmn:exclusiveGateway id="riskGateway"/>
                    <bpmn:userTask id="secCountersign" name="安全委员会会签"
                        flowable:assignee="${nodeAssignee}"
                        iam:approvalMode="QUORUM_COUNT"
                        iam:quorumThreshold="2"
                        iam:assigneeStrategy="SPECIFIC_USERS"
                        iam:assigneeConfig="{&quot;userIds&quot;:[&quot;3001&quot;,&quot;3002&quot;,&quot;3003&quot;]}"
                        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true">
                      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
                          flowable:collection="${iamAssigneeResolver.resolve(execution)}"
                          flowable:elementVariable="nodeAssignee">
                        <bpmn:completionCondition>${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
                      </bpmn:multiInstanceLoopCharacteristics>
                    </bpmn:userTask>
                    <bpmn:serviceTask id="ccAudit" name="抄送审计官"
                        flowable:delegateExpression="${iamCcDelegate}"
                        iam:nodeType="CC"
                        iam:ccConfig="{&quot;userIds&quot;:[&quot;9001&quot;]}"/>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="leaderApproval"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="leaderApproval" targetRef="riskGateway"/>
                    <bpmn:sequenceFlow id="fHigh" sourceRef="riskGateway" targetRef="secCountersign">
                      <bpmn:conditionExpression>${durationHours > 168}</bpmn:conditionExpression>
                    </bpmn:sequenceFlow>
                    <bpmn:sequenceFlow id="fNormal" sourceRef="riskGateway" targetRef="ccAudit">
                      <bpmn:conditionExpression>${durationHours &lt;= 168}</bpmn:conditionExpression>
                    </bpmn:sequenceFlow>
                    <bpmn:sequenceFlow id="f3" sourceRef="secCountersign" targetRef="ccAudit"/>
                    <bpmn:sequenceFlow id="f4" sourceRef="ccAudit" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;

        var deploy = adapter.deployBpmn(1L, "multi_stage_full", "多级审批测试流", bpmnXml);
        assertThat(deploy.version()).isEqualTo(1);

        Map<String, Object> vars = new HashMap<>();
        vars.put("tenantId", 1L);
        vars.put("businessKey", "88001");
        vars.put("applicantUserId", "1001");
        vars.put("applicantUserIdLong", 1001L);
        vars.put("applicantDepartmentId", 300L);
        vars.put("durationHours", 240);
        vars.put("targetId", 500L);

        var started = adapter.startProcessByKey(1L, "multi_stage_full", "88001", vars);

        // Step 1: Dept leader L1 (2001) gets task -> transfer to 2009 -> before-add-sign to 2010 -> resolve -> approve
        var leaderTasks = adapter.listPendingTasks(1L, 2001L);
        assertThat(leaderTasks).hasSize(1);
        String t1 = leaderTasks.get(0).taskId();

        adapter.transferTask(1L, t1, 2001L, 2009L, "出差转办");
        assertThat(adapter.listPendingTasks(1L, 2009L)).hasSize(1);

        adapter.addSignTask(1L, t1, 2009L, AddSignMode.BEFORE, List.of(2010L), "请架构师先核查");
        assertThat(adapter.listPendingTasks(1L, 2010L)).hasSize(1);
        var resolveRes = adapter.approveTask(1L, t1, 2010L, "核查无误");
        assertThat(resolveRes.processCompleted()).isFalse();
        assertThat(adapter.listPendingTasks(1L, 2009L)).hasSize(1);

        // Approve leader node -> routes to high-risk secCountersign (3 approvers, quorum=2)
        adapter.approveTask(1L, t1, 2009L, "同意");
        assertThat(adapter.listPendingTasks(1L, 3001L)).hasSize(1);
        assertThat(adapter.listPendingTasks(1L, 3002L)).hasSize(1);
        assertThat(adapter.listPendingTasks(1L, 3003L)).hasSize(1);

        // Return from secCountersign back to previous node (leaderApproval)
        String secTask1 = adapter.listPendingTasks(1L, 3001L).get(0).taskId();
        var returnables = adapter.listReturnableNodes(1L, secTask1);
        assertThat(returnables).extracting(FlowableEnginePort.ReturnableNode::activityId).contains("leaderApproval");

        adapter.returnTask(1L, secTask1, 3001L, ReturnTargetType.PREVIOUS_NODE, null, "补充说明");
        // Leader 2001 gets task again and approves
        String t1Again = adapter.listPendingTasks(1L, 2001L).get(0).taskId();
        adapter.approveTask(1L, t1Again, 2001L, "二次同意");

        // Now quorum 2-of-3 in secCountersign: 3001 & 3002 approve -> completes node -> triggers CC -> completes process
        String s1 = adapter.listPendingTasks(1L, 3001L).get(0).taskId();
        String s2 = adapter.listPendingTasks(1L, 3002L).get(0).taskId();
        assertThat(adapter.approveTask(1L, s1, 3001L, "同意1").processCompleted()).isFalse();
        var finalRes = adapter.approveTask(1L, s2, 3002L, "同意2");
        assertThat(finalRes.processCompleted())
                .withFailMessage(() -> "Remaining tasks=" + processEngine.getTaskService().createTaskQuery()
                        .processInstanceId(started.processInstanceId()).list()
                        + ", vars=" + processEngine.getRuntimeService().getVariables(started.processInstanceId()))
                .isTrue();
        assertThat(finalRes.finalStatus()).isEqualTo("APPROVED");

        // Verify CC was written for user 9001 and highlight data captured
        assertThat(ccRecords).anyMatch(c -> c.ccUserId() == 9001L && "88001".equals(c.businessKey()));
        var highlight = adapter.getHighlightData(1L, started.processInstanceId());
        assertThat(highlight.completedActivityIds()).contains("leaderApproval", "secCountersign", "ccAudit");
    }

    @Test
    void blocksStartFailClosedWhenNoEligibleApproverAfterAntiSelfExclusion() {
        String selfOnlyBpmn = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:flowable="http://flowable.org/bpmn"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="self_only_block" name="防自审阻断" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:userTask id="t1" name="仅含申请人"
                        flowable:assignee="${nodeAssignee}"
                        iam:approvalMode="OR_SIGN"
                        iam:assigneeStrategy="SPECIFIC_USERS"
                        iam:assigneeConfig="{&quot;userIds&quot;:[&quot;1001&quot;]}"
                        iam:emptyAssigneePolicy="BLOCK">
                      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
                          flowable:collection="${iamAssigneeResolver.resolve(execution)}"
                          flowable:elementVariable="nodeAssignee">
                        <bpmn:completionCondition>${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
                      </bpmn:multiInstanceLoopCharacteristics>
                    </bpmn:userTask>
                    <bpmn:endEvent id="e"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="s" targetRef="t1"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="t1" targetRef="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        adapter.deployBpmn(1L, "self_only_block", "防自审阻断", selfOnlyBpmn);

        Map<String, Object> vars = new HashMap<>();
        vars.put("tenantId", 1L);
        vars.put("businessKey", "88002");
        vars.put("applicantUserId", "1001");
        vars.put("applicantUserIdLong", 1001L);

        assertThatThrownBy(() -> adapter.startProcessByKey(1L, "self_only_block", "88002", vars))
                .hasMessageContaining("IAM_APPROVAL_NO_ELIGIBLE_APPROVER");
    }

    @Test
    void supportsDynamicAfterAddSignInjection() {
        String simpleBpmn = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:flowable="http://flowable.org/bpmn"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="after_add_sign_flow" name="后加签测试流" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:userTask id="t1" name="初审"
                        flowable:assignee="2001"
                        iam:approvalMode="OR_SIGN"
                        iam:allowAddSign="true"/>
                    <bpmn:endEvent id="e"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="s" targetRef="t1"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="t1" targetRef="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        adapter.deployBpmn(1L, "after_add_sign_flow", "后加签测试流", simpleBpmn);

        Map<String, Object> vars = new HashMap<>();
        vars.put("tenantId", 1L);
        vars.put("businessKey", "88003");
        vars.put("applicantUserId", "1001");
        vars.put("applicantUserIdLong", 1001L);
        adapter.startProcessByKey(1L, "after_add_sign_flow", "88003", vars);

        String t1 = adapter.listPendingTasks(1L, 2001L).get(0).taskId();
        adapter.addSignTask(1L, t1, 2001L, AddSignMode.AFTER, List.of(4001L), "后加签法务复核");

        var res1 = adapter.approveTask(1L, t1, 2001L, "初审通过");
        assertThat(res1.processCompleted()).isFalse();

        var afterTasks = adapter.listPendingTasks(1L, 4001L);
        assertThat(afterTasks).hasSize(1);
        var res2 = adapter.approveTask(1L, afterTasks.get(0).taskId(), 4001L, "法务复核通过");
        assertThat(res2.processCompleted()).isTrue();
        assertThat(res2.finalStatus()).isEqualTo("APPROVED");
    }
}
