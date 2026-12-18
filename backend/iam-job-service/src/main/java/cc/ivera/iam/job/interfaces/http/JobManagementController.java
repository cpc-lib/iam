package cc.ivera.iam.job.interfaces.http;

import cc.ivera.iam.job.application.service.ListJobExecutionsUseCase;
import cc.ivera.iam.job.application.service.ListJobsUseCase;
import cc.ivera.iam.job.application.service.PauseJobUseCase;
import cc.ivera.iam.job.application.service.ResumeJobUseCase;
import cc.ivera.iam.job.application.service.TriggerJobUseCase;
import cc.ivera.iam.job.domain.model.JobDefinition;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.job.interfaces.http.dto.JobDefinitionDto;
import cc.ivera.iam.job.interfaces.http.dto.JobExecutionLogDto;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/jobs")
@ConditionalOnProperty(prefix = "iam.job", name = "enabled", havingValue = "true")
public class JobManagementController {

    private final ListJobsUseCase listJobsUseCase;
    private final TriggerJobUseCase triggerJobUseCase;
    private final ListJobExecutionsUseCase listJobExecutionsUseCase;
    private final PauseJobUseCase pauseJobUseCase;
    private final ResumeJobUseCase resumeJobUseCase;
    private final long platformTenantId;

    public JobManagementController(
            ListJobsUseCase listJobsUseCase,
            TriggerJobUseCase triggerJobUseCase,
            ListJobExecutionsUseCase listJobExecutionsUseCase,
            PauseJobUseCase pauseJobUseCase,
            ResumeJobUseCase resumeJobUseCase) {
        this(listJobsUseCase, triggerJobUseCase, listJobExecutionsUseCase, pauseJobUseCase, resumeJobUseCase, 10001L);
    }

    @Autowired
    public JobManagementController(
            ListJobsUseCase listJobsUseCase,
            TriggerJobUseCase triggerJobUseCase,
            ListJobExecutionsUseCase listJobExecutionsUseCase,
            PauseJobUseCase pauseJobUseCase,
            ResumeJobUseCase resumeJobUseCase,
            @Value("${iam.job.platform-tenant-id:10001}") long platformTenantId) {
        this.listJobsUseCase = listJobsUseCase;
        this.triggerJobUseCase = triggerJobUseCase;
        this.listJobExecutionsUseCase = listJobExecutionsUseCase;
        this.pauseJobUseCase = pauseJobUseCase;
        this.resumeJobUseCase = resumeJobUseCase;
        this.platformTenantId = platformTenantId;
    }

    @GetMapping
    @RequirePermission(resource = "job", operation = "read")
    public ResponseEntity<ApiResponse<List<JobDefinitionDto>>> listJobs(HttpServletRequest servletRequest) {
        requirePlatformTenant(servletRequest);
        String traceId = UUID.randomUUID().toString();
        List<JobDefinitionDto> dtos = listJobsUseCase.listJobs().stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @PostMapping("/{jobCode}/trigger")
    @RequirePermission(resource = "job", operation = "execute")
    public ResponseEntity<ApiResponse<JobExecutionLogDto>> triggerJob(
            @PathVariable String jobCode, HttpServletRequest servletRequest) {
        long initiatorTenantId = requirePlatformTenant(servletRequest);
        String traceId = UUID.randomUUID().toString();
        JobExecutionLog executionLog = triggerJobUseCase.trigger(jobCode, initiatorTenantId);
        return ResponseEntity.ok(ApiResponse.ok(toDto(executionLog), traceId));
    }

    @PostMapping("/{jobCode}/pause")
    @RequirePermission(resource = "job", operation = "pause")
    public ResponseEntity<ApiResponse<JobDefinitionDto>> pauseJob(
            @PathVariable String jobCode, HttpServletRequest servletRequest) {
        requirePlatformTenant(servletRequest);
        String traceId = UUID.randomUUID().toString();
        JobDefinition job = pauseJobUseCase.pause(jobCode);
        return ResponseEntity.ok(ApiResponse.ok(toDto(job), traceId));
    }

    @PostMapping("/{jobCode}/resume")
    @RequirePermission(resource = "job", operation = "resume")
    public ResponseEntity<ApiResponse<JobDefinitionDto>> resumeJob(
            @PathVariable String jobCode, HttpServletRequest servletRequest) {
        requirePlatformTenant(servletRequest);
        String traceId = UUID.randomUUID().toString();
        JobDefinition job = resumeJobUseCase.resume(jobCode);
        return ResponseEntity.ok(ApiResponse.ok(toDto(job), traceId));
    }

    @GetMapping("/{jobCode}/executions")
    @RequirePermission(resource = "job", operation = "read")
    public ResponseEntity<ApiResponse<List<JobExecutionLogDto>>> listExecutions(
            @PathVariable String jobCode,
            @RequestParam(defaultValue = "50") int limit,
            HttpServletRequest servletRequest) {
        requirePlatformTenant(servletRequest);
        String traceId = UUID.randomUUID().toString();
        List<JobExecutionLogDto> dtos = listJobExecutionsUseCase.listExecutions(jobCode, limit).stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    private long requirePlatformTenant(HttpServletRequest servletRequest) {
        Long callerTenantId = TrustedRequestContextResolver.resolveOptionalTenantId(servletRequest, null);
        if (callerTenantId == null || callerTenantId != platformTenantId) {
            throw new TrustedContextViolationException(
                    "IAM_PLATFORM_TENANT_REQUIRED",
                    "cluster-wide job controls require platform tenant context");
        }
        return callerTenantId;
    }

    private JobDefinitionDto toDto(JobDefinition job) {
        return new JobDefinitionDto(
                String.valueOf(job.getId()),
                job.getJobCode(),
                job.getJobName(),
                job.getCronExpression(),
                job.getStatus().name(),
                job.getDescription(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getLastExecutionTime());
    }

    private JobExecutionLogDto toDto(JobExecutionLog log) {
        return new JobExecutionLogDto(
                String.valueOf(log.getId()),
                log.getJobCode(),
                log.getExecutionId(),
                String.valueOf(log.getInitiatorTenantId()),
                log.getStatus().name(),
                log.getStartTime(),
                log.getEndTime(),
                log.getItemsProcessed(),
                log.getItemsConverged(),
                sanitizeErrorMessage(log.getErrorMessage()),
                log.getCreatedAt());
    }

    private static String sanitizeErrorMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String singleLine = raw.replace('\r', ' ').replace('\n', ' ').trim();
        return singleLine.length() > 256 ? singleLine.substring(0, 256) + "..." : singleLine;
    }
}
