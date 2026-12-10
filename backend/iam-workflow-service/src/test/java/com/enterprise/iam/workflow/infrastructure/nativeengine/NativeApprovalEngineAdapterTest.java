package com.enterprise.iam.workflow.infrastructure.nativeengine;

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
import com.enterprise.iam.workflow.domain.service.NativeBpmnGraphParser;
import com.enterprise.iam.workflow.domain.service.NativeConditionEvaluator;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Full end-to-end test of NativeApprovalEngineAdapter running real MyBatis XML SQL against H2 (MySQL mode)
 * with V2__native_approval_engine.sql schema.
 */
class NativeApprovalEngineAdapterTest {

    private SqlSession sqlSession;
    private NativeApprovalEngineAdapter adapter;
    private List<WorkflowCcRecord> ccRecords;

    @BeforeEach
    void setUp() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:native_wf_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        ds.setPassword("");

        // Apply actual V2 Flyway SQL to validate DDL + XML Mapper compatibility together
        try (Connection conn = ds.getConnection();
             InputStream ddlStream = getClass().getResourceAsStream("/db/migration/V2__native_approval_engine.sql")) {
            assertThat(ddlStream).isNotNull();
            String ddl = new String(ddlStream.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?m)^--.*$", "");
            for (String stmt : ddl.split(";")) {
                String trimmed = stmt.trim();
                if (!trimmed.isEmpty()) {
                    try (Statement s = conn.createStatement()) {
                        s.execute(trimmed);
                    }
                }
            }
        }

        Configuration mybatisCfg = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        mybatisCfg.setMapUnderscoreToCamelCase(true);
        mybatisCfg.setArgNameBasedConstructorAutoMapping(true);
        try (InputStream xmlStream = getClass().getResourceAsStream("/mapper/NativeEnginePersistenceMapper.xml")) {
            assertThat(xmlStream).isNotNull();
            new XMLMapperBuilder(xmlStream, mybatisCfg, "mapper/NativeEnginePersistenceMapper.xml",
                    mybatisCfg.getSqlFragments()).parse();
        }
        SqlSessionFactory factory = new SqlSessionFactoryBuilder().build(mybatisCfg);
        sqlSession = factory.openSession(true);
        NativeEnginePersistenceMapper mapper = sqlSession.getMapper(NativeEnginePersistenceMapper.class);

        ccRecords = new ArrayList<>();
        IdentityDirectoryClientPort identityClient = mock(IdentityDirectoryClientPort.class);
        OrganizationLeaderClientPort orgClient = mock(OrganizationLeaderClientPort.class);
        when(orgClient.getLeaderChain(anyLong(), anyLong(), anyInt())).thenReturn(List.of(
                new OrganizationLeaderClientPort.LeaderChainNode(1, 300L, "pay", "Pay Team", 2001L),
                new OrganizationLeaderClientPort.LeaderChainNode(2, 200L, "rd", "R&D", 2002L)));

        WorkflowInstanceExtRepository extRepo = mock(WorkflowInstanceExtRepository.class);
        when(extRepo.findByProcessInstanceId(anyLong(), anyString())).thenReturn(Optional.empty());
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

        ObjectMapper objectMapper = new ObjectMapper();
        AtomicLong idGen = new AtomicLong(1000L);
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

        adapter = new NativeApprovalEngineAdapter(
                mapper,
                new NativeBpmnGraphParser(),
                new NativeConditionEvaluator(),
                new CountersignDecisionEvaluator(),
                new NativeAssigneeResolver(identityClient, orgClient, objectMapper),
                extRepo,
                ccRepo,
                logRepo,
                idGen::incrementAndGet,
                objectMapper,
                clock);
    }

    @AfterEach
    void tearDown() {
        if (sqlSession != null) {
            sqlSession.close();
        }
    }

    @Test
    void runsFullMultiStageDeptLeaderCountersignReturnTransferBeforeAfterAddSignAndCc() {
        String bpmnXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:flowable="http://flowable.org/bpmn"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="native_multi_stage" name="自研多级审批测试流" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:userTask id="leaderApproval" name="直属主管审批"
                        iam:approvalMode="OR_SIGN"
                        iam:assigneeStrategy="DEPT_LEADER"
                        iam:assigneeConfig="{&quot;deptLevel&quot;:1}"
                        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true"/>
                    <bpmn:exclusiveGateway id="riskGateway"/>
                    <bpmn:userTask id="secCountersign" name="安全委员会会签"
                        iam:approvalMode="QUORUM_COUNT"
                        iam:quorumThreshold="2"
                        iam:assigneeStrategy="SPECIFIC_USERS"
                        iam:assigneeConfig="{&quot;userIds&quot;:[&quot;3001&quot;,&quot;3002&quot;,&quot;3003&quot;]}"
                        iam:allowReturn="true" iam:allowTransfer="true" iam:allowAddSign="true"/>
                    <bpmn:serviceTask id="ccAudit" name="抄送审计官"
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

        var dep = adapter.deployBpmn(1L, "native_multi_stage", "自研多级审批测试流", bpmnXml);
        assertThat(dep.version()).isEqualTo(1);

        Map<String, Object> vars = new HashMap<>();
        vars.put("tenantId", 1L);
        vars.put("businessKey", "99001");
        vars.put("applicantUserId", "1001");
        vars.put("applicantUserIdLong", 1001L);
        vars.put("applicantDepartmentId", 300L);
        vars.put("durationHours", 240);
        vars.put("targetId", 500L);

        var started = adapter.startProcessByKey(1L, "native_multi_stage", "99001", vars);

        // 1. Dept leader L1 (2001) -> transfer to 2009 -> before-add-sign 2010 -> resolve -> chained after-add-sign [4001, 4002]
        var leaderTasks = adapter.listPendingTasks(1L, 2001L);
        assertThat(leaderTasks).hasSize(1);
        String t1 = leaderTasks.get(0).taskId();

        adapter.transferTask(1L, t1, 2001L, 2009L, "出差转办");
        assertThat(adapter.listPendingTasks(1L, 2009L)).hasSize(1);

        adapter.addSignTask(1L, t1, 2009L, AddSignMode.BEFORE, List.of(2010L), "请架构师先核查");
        assertThat(adapter.listPendingTasks(1L, 2010L)).hasSize(1);
        assertThat(adapter.approveTask(1L, t1, 2010L, "核查无误").processCompleted()).isFalse();
        assertThat(adapter.listPendingTasks(1L, 2009L)).hasSize(1);

        // Chained after-add-sign [4001 -> 4002]
        adapter.addSignTask(1L, t1, 2009L, AddSignMode.AFTER, List.of(4001L, 4002L), "追加法务与财务复核");
        assertThat(adapter.approveTask(1L, t1, 2009L, "同意").processCompleted()).isFalse();

        // 4001 approves -> chains to 4002 -> 4002 approves -> enters high-risk secCountersign (3 approvers)
        String afterTask1 = adapter.listPendingTasks(1L, 4001L).get(0).taskId();
        assertThat(adapter.approveTask(1L, afterTask1, 4001L, "法务同意").processCompleted()).isFalse();
        String afterTask2 = adapter.listPendingTasks(1L, 4002L).get(0).taskId();
        assertThat(adapter.approveTask(1L, afterTask2, 4002L, "财务同意").processCompleted()).isFalse();

        assertThat(adapter.listPendingTasks(1L, 3001L)).hasSize(1);
        assertThat(adapter.listPendingTasks(1L, 3002L)).hasSize(1);
        assertThat(adapter.listPendingTasks(1L, 3003L)).hasSize(1);

        // 2. Return to previous node (leaderApproval) and re-approve
        String secTask1 = adapter.listPendingTasks(1L, 3001L).get(0).taskId();
        var returnables = adapter.listReturnableNodes(1L, secTask1);
        assertThat(returnables).extracting(FlowableEnginePort.ReturnableNode::activityId).contains("leaderApproval");

        adapter.returnTask(1L, secTask1, 3001L, ReturnTargetType.PREVIOUS_NODE, null, "补充理由");
        String t1Again = adapter.listPendingTasks(1L, 2001L).get(0).taskId();
        adapter.approveTask(1L, t1Again, 2001L, "二次同意");

        // 3. Quorum 2-of-3: 3003 rejects (still pending), 3001 & 3002 approve -> completes & triggers CC
        String s3 = adapter.listPendingTasks(1L, 3003L).get(0).taskId();
        String s1 = adapter.listPendingTasks(1L, 3001L).get(0).taskId();
        String s2 = adapter.listPendingTasks(1L, 3002L).get(0).taskId();
        assertThat(adapter.rejectTask(1L, s3, 3003L, "保留意见").processCompleted()).isFalse();
        assertThat(adapter.approveTask(1L, s1, 3001L, "同意1").processCompleted()).isFalse();
        var finalRes = adapter.approveTask(1L, s2, 3002L, "同意2");
        assertThat(finalRes.processCompleted()).isTrue();
        assertThat(finalRes.finalStatus()).isEqualTo("APPROVED");

        // 4. Verify CC and highlight data
        assertThat(ccRecords).anyMatch(c -> c.ccUserId() == 9001L && "99001".equals(c.businessKey()));
        var highlight = adapter.getHighlightData(1L, started.processInstanceId());
        assertThat(highlight.completedActivityIds()).contains("leaderApproval", "secCountersign", "ccAudit");
        assertThat(highlight.completedFlowIds()).contains("f1", "f2", "fHigh", "f3", "f4");
    }

    @Test
    void supportsReturnToApplicantAndResubmitAndFailClosedEmptyApprover() {
        String bpmnXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="native_revise_test" name="退回重提测试" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:userTask id="t1" name="初审"
                        iam:approvalMode="OR_SIGN"
                        iam:assigneeStrategy="SPECIFIC_USERS"
                        iam:assigneeConfig="{&quot;userIds&quot;:[&quot;2001&quot;]}"
                        iam:allowReturn="true"/>
                    <bpmn:endEvent id="e"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="s" targetRef="t1"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="t1" targetRef="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        adapter.deployBpmn(1L, "native_revise_test", "退回重提测试", bpmnXml);

        Map<String, Object> vars = new HashMap<>();
        vars.put("tenantId", 1L);
        vars.put("businessKey", "99002");
        vars.put("applicantUserId", "1001");
        vars.put("applicantUserIdLong", 1001L);
        var started = adapter.startProcessByKey(1L, "native_revise_test", "99002", vars);

        String taskId = adapter.listPendingTasks(1L, 2001L).get(0).taskId();
        var ret = adapter.returnTask(1L, taskId, 2001L, ReturnTargetType.APPLICANT, null, "请补充工单号");
        assertThat(ret.finalStatus()).isEqualTo("RETURNED_FOR_REVISION");
        assertThat(adapter.listPendingTasks(1L, 1001L)).hasSize(1);

        adapter.resubmitReturnedProcess(1L, started.processInstanceId(), 1001L, "已补充工单号 INC-100", 72);
        assertThat(adapter.listPendingTasks(1L, 2001L)).hasSize(1);

        // Fail-Closed when only applicant is configured as approver
        String selfOnlyXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="native_self_only" name="防自审" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:userTask id="t1" name="仅含申请人"
                        iam:approvalMode="OR_SIGN"
                        iam:assigneeStrategy="SPECIFIC_USERS"
                        iam:assigneeConfig="{&quot;userIds&quot;:[&quot;1001&quot;]}"
                        iam:emptyAssigneePolicy="BLOCK"/>
                    <bpmn:endEvent id="e"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="s" targetRef="t1"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="t1" targetRef="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        adapter.deployBpmn(1L, "native_self_only", "防自审", selfOnlyXml);
        assertThatThrownBy(() -> adapter.startProcessByKey(1L, "native_self_only", "99003", vars))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IAM_APPROVAL_NO_ELIGIBLE_APPROVER");
    }
}
