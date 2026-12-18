package cc.ivera.iam.job.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.job.application.service.ListJobExecutionsUseCase;
import cc.ivera.iam.job.application.service.ListJobsUseCase;
import cc.ivera.iam.job.application.service.PauseJobUseCase;
import cc.ivera.iam.job.application.service.ResumeJobUseCase;
import cc.ivera.iam.job.application.service.TriggerJobUseCase;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.job.domain.model.JobExecutionStatus;
import cc.ivera.iam.job.interfaces.http.dto.JobExecutionLogDto;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobManagementControllerTest {

    private final TriggerJobUseCase triggerJobUseCase = mock(TriggerJobUseCase.class);
    private final JobManagementController controller = new JobManagementController(
            mock(ListJobsUseCase.class),
            triggerJobUseCase,
            mock(ListJobExecutionsUseCase.class),
            mock(PauseJobUseCase.class),
            mock(ResumeJobUseCase.class),
            10001L);

    @Test
    void manualTriggerPersistsTrustedPlatformTenantAndReturnsItAsString() {
        Instant now = Instant.parse("2026-12-12T00:00:00Z");
        JobExecutionLog executionLog = new JobExecutionLog(
                1L, "STORAGE_QUOTA_AUDIT", "execution-1", 10001L,
                JobExecutionStatus.SUCCESS, now, now, 3, 3, null, now);
        when(triggerJobUseCase.trigger("STORAGE_QUOTA_AUDIT", 10001L)).thenReturn(executionLog);
        MockHttpServletRequest request = requestWithTenant(10001L);

        ResponseEntity<ApiResponse<JobExecutionLogDto>> response =
                controller.triggerJob("STORAGE_QUOTA_AUDIT", request);

        verify(triggerJobUseCase).trigger("STORAGE_QUOTA_AUDIT", 10001L);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().data().initiatorTenantId()).isEqualTo("10001");
    }

    @Test
    void ordinaryTenantCannotTriggerPlatformJob() {
        MockHttpServletRequest request = requestWithTenant(20001L);

        assertThatThrownBy(() -> controller.triggerJob("STORAGE_QUOTA_AUDIT", request))
                .isInstanceOf(TrustedContextViolationException.class)
                .hasMessageContaining("platform tenant");
        verify(triggerJobUseCase, never()).trigger(anyString(), anyLong());
    }

    private static MockHttpServletRequest requestWithTenant(long tenantId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, new TrustedRequestContext(
                tenantId, 30001L, 40001L, "token-1", "request-1",
                Instant.parse("2026-12-12T01:00:00Z")));
        return request;
    }
}
