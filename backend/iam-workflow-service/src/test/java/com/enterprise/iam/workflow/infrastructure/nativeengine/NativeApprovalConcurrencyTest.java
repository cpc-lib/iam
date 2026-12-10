package com.enterprise.iam.workflow.infrastructure.nativeengine;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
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
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Concurrency & optimistic-locking race test for the Native approval engine (DEF-014).
 * Verifies that two threads concurrently approving the exact same task result in exactly
 * one winner and one rejected race conflict with zero duplicate completion.
 */
class NativeApprovalConcurrencyTest {

    private static final String SIMPLE_OR_SIGN_BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                              xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                              id="Defs_Race" targetNamespace="http://enterprise-iam.com/workflow">
              <bpmn:process id="race_test_wf" name="并发测试流程" isExecutable="true">
                <bpmn:startEvent id="start"/>
                <bpmn:userTask id="mgrNode" name="主管审批"
                    iam:nodeType="APPROVAL" iam:approvalMode="OR_SIGN" iam:quorumThreshold="1"
                    iam:assigneeStrategy="SPECIFIC_USERS" iam:assigneeConfig='{"userIds":["501"]}'
                    iam:emptyAssigneePolicy="BLOCK"/>
                <bpmn:endEvent id="end"/>
                <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="mgrNode"/>
                <bpmn:sequenceFlow id="f2" sourceRef="mgrNode" targetRef="end"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    @Test
    void concurrentApprovalOnSameTaskAllowsExactlyOneWinnerViaOptimisticLock() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:native_race_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        ds.setPassword("");

        executeSqlResource(ds, "/db/migration/V2__native_approval_engine.sql");
        executeSqlResource(ds, "/db/migration/V3__native_task_due_at.sql");

        Configuration cfg = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        cfg.setArgNameBasedConstructorAutoMapping(true);
        try (InputStream xml = getClass().getResourceAsStream("/mapper/NativeEnginePersistenceMapper.xml")) {
            new XMLMapperBuilder(xml, cfg, "mapper/NativeEnginePersistenceMapper.xml", cfg.getSqlFragments()).parse();
        }
        SqlSessionFactory factory = new SqlSessionFactoryBuilder().build(cfg);

        AtomicLong idSeq = new AtomicLong(10000L);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T06:00:00Z"), ZoneOffset.UTC);

        String taskId;
        try (SqlSession setupSession = factory.openSession(true)) {
            NativeApprovalEngineAdapter setupAdapter = buildAdapter(setupSession, idSeq, fixedClock);
            setupAdapter.deployBpmn(1001L, "race_test_wf", "并发测试流程", SIMPLE_OR_SIGN_BPMN);
            setupAdapter.startProcessByKey(1001L, "race_test_wf", "biz-race-1",
                    Map.of("applicantUserIdLong", 100L, "targetId", 1L));
            var pending = setupAdapter.listPendingTasks(1001L, 501L);
            assertThat(pending).hasSize(1);
            taskId = pending.get(0).taskId();
        }

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Runnable worker = () -> {
                try (SqlSession threadSession = factory.openSession(true)) {
                    NativeApprovalEngineAdapter threadAdapter = buildAdapter(threadSession, idSeq, fixedClock);
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    threadAdapter.approveTask(1001L, taskId, 501L, "并发同意");
                    winners.incrementAndGet();
                } catch (IllegalStateException | IllegalArgumentException ex) {
                    conflicts.incrementAndGet();
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            };

            Future<?> f1 = pool.submit(worker);
            Future<?> f2 = pool.submit(worker);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);
    }

    @Test
    void nativeBpmnTimeoutAttributesPopulateDueAtAndTriggerOverdueQuery() throws Exception {
        String slaBpmn = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:iam="http://enterprise-iam.com/schema/bpmn"
                                  id="Defs_Sla" targetNamespace="http://enterprise-iam.com/workflow">
                  <bpmn:process id="sla_test_wf" name="超时测试流程" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:userTask id="mgrNode" name="主管审批"
                        iam:nodeType="APPROVAL" iam:approvalMode="OR_SIGN" iam:quorumThreshold="1"
                        iam:assigneeStrategy="SPECIFIC_USERS" iam:assigneeConfig='{"userIds":["501"]}'
                        iam:emptyAssigneePolicy="BLOCK" iam:timeoutHours="2" iam:timeoutAction="AUTO_APPROVE"/>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="mgrNode"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="mgrNode" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;

        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:native_sla_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        ds.setPassword("");

        executeSqlResource(ds, "/db/migration/V2__native_approval_engine.sql");
        executeSqlResource(ds, "/db/migration/V3__native_task_due_at.sql");

        Configuration cfg = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        cfg.setMapUnderscoreToCamelCase(true);
        cfg.setArgNameBasedConstructorAutoMapping(true);
        try (InputStream xml = getClass().getResourceAsStream("/mapper/NativeEnginePersistenceMapper.xml")) {
            new XMLMapperBuilder(xml, cfg, "mapper/NativeEnginePersistenceMapper.xml", cfg.getSqlFragments()).parse();
        }
        SqlSessionFactory factory = new SqlSessionFactoryBuilder().build(cfg);

        AtomicLong idSeq = new AtomicLong(20000L);
        Instant startAt = Instant.parse("2026-12-10T06:00:00Z");
        try (SqlSession session = factory.openSession(true)) {
            NativeApprovalEngineAdapter adapter = buildAdapter(session, idSeq, Clock.fixed(startAt, ZoneOffset.UTC));
            adapter.deployBpmn(1001L, "sla_test_wf", "超时测试流程", slaBpmn);
            adapter.startProcessByKey(1001L, "sla_test_wf", "biz-sla-1",
                    Map.of("applicantUserIdLong", 100L, "targetId", 1L));

            NativeEnginePersistenceMapper mapper = session.getMapper(NativeEnginePersistenceMapper.class);
            assertThat(mapper.selectOverduePendingTasks(startAt.plusSeconds(3600), 10)).isEmpty();
            var overdue = mapper.selectOverduePendingTasks(startAt.plusSeconds(7201), 10);
            assertThat(overdue).hasSize(1);
            assertThat(overdue.get(0).timeoutAction()).isEqualTo("AUTO_APPROVE");
            assertThat(overdue.get(0).dueAt()).isEqualTo(startAt.plusSeconds(7200));
        }
    }

    private static NativeApprovalEngineAdapter buildAdapter(
            SqlSession session, AtomicLong idSeq, Clock clock) {
        NativeEnginePersistenceMapper mapper = session.getMapper(NativeEnginePersistenceMapper.class);
        IdentityDirectoryClientPort idClient = mock(IdentityDirectoryClientPort.class);
        OrganizationLeaderClientPort orgClient = mock(OrganizationLeaderClientPort.class);
        when(idClient.resolveActiveUsers(anyLong(), any(), any(), any())).thenReturn(List.of());
        ObjectMapper objectMapper = new ObjectMapper();
        return new NativeApprovalEngineAdapter(
                mapper,
                new NativeBpmnGraphParser(),
                new NativeConditionEvaluator(),
                new CountersignDecisionEvaluator(),
                new NativeAssigneeResolver(idClient, orgClient, objectMapper, false),
                mock(WorkflowInstanceExtRepository.class),
                mock(WorkflowCcRepository.class),
                mock(WorkflowActionLogRepository.class),
                idSeq::incrementAndGet,
                objectMapper,
                clock);
    }

    private static void executeSqlResource(JdbcDataSource ds, String resourcePath) throws Exception {
        try (Connection conn = ds.getConnection();
             InputStream is = NativeApprovalConcurrencyTest.class.getResourceAsStream(resourcePath)) {
            assertThat(is).isNotNull();
            String ddl = new String(is.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
            for (String stmt : ddl.split(";")) {
                String trimmed = stmt.trim();
                if (!trimmed.isEmpty()) {
                    try (Statement s = conn.createStatement()) {
                        s.execute(trimmed);
                    }
                }
            }
        }
    }
}
