package com.enterprise.iam.workflow;

import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.service.HandleApprovalTaskUseCase;
import com.enterprise.iam.workflow.application.service.QueryWorkflowWorkbenchUseCase;
import com.enterprise.iam.workflow.domain.model.ApprovalMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.AssigneeStrategy;
import com.enterprise.iam.workflow.domain.model.EmptyAssigneePolicy;
import com.enterprise.iam.workflow.domain.service.BpmnSecurityValidator;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeAssigneeResolver;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeTaskTimeoutScanner;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeOverdueTaskRow;
import com.enterprise.iam.workflow.interfaces.http.WorkflowTaskController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security, Fail-Closed resolver, XXE defense, and Native SLA timeout scanner tests (DEF-002, DEF-008, DEF-014).
 */
class WorkflowSecurityAndTimeoutTest {

    @Test
    void workflowTaskControllerRejectsCrossTenantAndCrossUserIdorWith403() throws Exception {
        HandleApprovalTaskUseCase taskUseCase = Mockito.mock(HandleApprovalTaskUseCase.class);
        QueryWorkflowWorkbenchUseCase queryUseCase = Mockito.mock(QueryWorkflowWorkbenchUseCase.class);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new WorkflowTaskController(taskUseCase, queryUseCase)).build();

        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2002L, 3003L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/workflow/tasks/task-1/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("{\"tenantId\": 9999, \"operatorUserId\": 2002, \"comment\": \"ok\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        mockMvc.perform(post("/api/v1/workflow/tasks/task-1/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("{\"tenantId\": 1001, \"operatorUserId\": 8888, \"comment\": \"ok\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SUBJECT_CONTEXT_MISMATCH"));
    }

    @Test
    void strictDirectoryValidationBlocksSpecificUsersWhenDirectoryReturnsEmpty() {
        IdentityDirectoryClientPort idClient = Mockito.mock(IdentityDirectoryClientPort.class);
        OrganizationLeaderClientPort orgClient = Mockito.mock(OrganizationLeaderClientPort.class);
        when(idClient.resolveActiveUsers(eq(1001L), any(), any(), any())).thenReturn(List.of());

        NativeAssigneeResolver strictResolver = new NativeAssigneeResolver(idClient, orgClient, new ObjectMapper(), true);
        ApprovalNodeExtension ext = new ApprovalNodeExtension(
                "node1", "审批节点", "APPROVAL", ApprovalMode.OR_SIGN, 1, AssigneeStrategy.SPECIFIC_USERS,
                "{\"userIds\":[\"501\"]}", EmptyAssigneePolicy.BLOCK, null,
                true, true, true, null);

        assertThatThrownBy(() -> strictResolver.resolveApprovers(1001L, ext, null, 100L, 10L, 1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IAM_APPROVAL_NO_ELIGIBLE_APPROVER");
    }

    @Test
    void nativeTaskTimeoutScannerProcessesAutoApproveAutoRejectAndRemind() {
        NativeEnginePersistenceMapper mapper = Mockito.mock(NativeEnginePersistenceMapper.class);
        HandleApprovalTaskUseCase taskUseCase = Mockito.mock(HandleApprovalTaskUseCase.class);
        WorkflowActionLogRepository logRepo = Mockito.mock(WorkflowActionLogRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T05:00:00Z"), ZoneOffset.UTC);

        when(mapper.selectOverduePendingTasks(any(), anyInt())).thenReturn(List.of(
                new NativeOverdueTaskRow(1001L, "t-1", "pid-1", "biz-1", "act1", "主管审批", "501", fixedClock.instant().minusSeconds(60), "AUTO_APPROVE"),
                new NativeOverdueTaskRow(1001L, "t-2", "pid-2", "biz-2", "act2", "安全审批", "502", fixedClock.instant().minusSeconds(60), "AUTO_REJECT"),
                new NativeOverdueTaskRow(1001L, "t-3", "pid-3", "biz-3", "act3", "经理审批", "503", fixedClock.instant().minusSeconds(60), "REMIND")
        ));

        NativeTaskTimeoutScanner scanner = new NativeTaskTimeoutScanner(
                mapper, taskUseCase, logRepo, () -> 999L, fixedClock);
        int handled = scanner.scanAndHandleOverdueTasks(50);

        assertThat(handled).isEqualTo(3);
        verify(taskUseCase).approveTask(1001L, "t-1", 501L, "[SLA 超时自动同意]");
        verify(taskUseCase).rejectTask(1001L, "t-2", 502L, "[SLA 超时自动驳回]");
        verify(logRepo).save(any());
        verify(mapper).clearTaskDueAt(1001L, "t-3");
    }

    @Test
    void bpmnSecurityValidatorRejectsXxePayload() {
        BpmnSecurityValidator validator = new BpmnSecurityValidator();
        String xxeXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL">
                  <process id="evil" isExecutable="true">
                    <startEvent id="start"/>
                    <endEvent id="end"/>
                  </process>
                </definitions>
                """;
        BpmnSecurityValidator.ValidationResult result = validator.validate(xxeXml);
        assertThat(result.valid()).isFalse();
    }
}
