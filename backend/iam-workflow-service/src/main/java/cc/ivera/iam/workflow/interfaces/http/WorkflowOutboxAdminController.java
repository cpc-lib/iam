package cc.ivera.iam.workflow.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 人工介入入口（DEF-171）：查看本租户工作流回调 Outbox 的死信（{@code DEAD_LETTER}）
 * 并重投或放弃。与通用 Outbox 管理端点语义对齐；工作流回调表无重投预算列，
 * 因此不提供 budget-grant，重投前必须先修复下游回调根因。
 */
@RestController
@RequestMapping("/admin/v1/workflow/outbox-events")
public class WorkflowOutboxAdminController {

    private static final Logger log = LoggerFactory.getLogger(WorkflowOutboxAdminController.class);

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final ObjectProvider<WorkflowCallbackOutboxRepository> outboxRepository;
    private final ObjectProvider<Clock> clock;

    public WorkflowOutboxAdminController(
            ObjectProvider<WorkflowCallbackOutboxRepository> outboxRepository,
            ObjectProvider<Clock> clock) {
        this.outboxRepository = outboxRepository;
        this.clock = clock;
    }

    private WorkflowCallbackOutboxRepository repository() {
        WorkflowCallbackOutboxRepository repository = outboxRepository.getIfAvailable();
        if (repository == null) {
            throw new OutboxAdminUnavailableMarker();
        }
        return repository;
    }

    /** 工作流引擎停用等场景下仓储不可用：明确 503，而不是 500 或静默空结果。 */
    private static final class OutboxAdminUnavailableMarker extends RuntimeException {
        OutboxAdminUnavailableMarker() {
            super("workflow callback outbox admin is unavailable");
        }
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(OutboxAdminUnavailableMarker.class)
    public ResponseEntity<ApiResponse<Void>> handleUnavailable(OutboxAdminUnavailableMarker exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("IAM_WORKFLOW_OUTBOX_ADMIN_UNAVAILABLE", traceId()));
    }

    @GetMapping
    @RequirePermission(resource = "outbox-event", operation = "read")
    public ResponseEntity<ApiResponse<List<WorkflowOutboxEventResponse>>> listDeadLetters(
            @RequestParam(value = "limit", required = false, defaultValue = "" + DEFAULT_LIMIT) int limit,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<WorkflowOutboxEventResponse> data = repository()
                .findDeadLetter(tenantId, clampLimit(limit)).stream()
                .map(WorkflowOutboxEventResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(data, traceId()));
    }

    @PostMapping("/{outboxEventId}/replay")
    @RequirePermission(resource = "outbox-event", operation = "replay")
    public ResponseEntity<ApiResponse<Void>> replay(
            @PathVariable("outboxEventId") String outboxEventId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long eventId = parseId(outboxEventId);
        boolean replayed = repository().replayDeadLetter(eventId, tenantId, currentInstant());
        if (!replayed) {
            return notDead();
        }
        log.warn("Workflow Outbox 死信已重投 tenantId={} eventId={}", tenantId, eventId);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId()));
    }

    @PostMapping("/{outboxEventId}/discard")
    @RequirePermission(resource = "outbox-event", operation = "discard")
    public ResponseEntity<ApiResponse<Void>> discard(
            @PathVariable("outboxEventId") String outboxEventId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long eventId = parseId(outboxEventId);
        boolean discarded = repository().discardDeadLetter(eventId, tenantId, currentInstant());
        if (!discarded) {
            return notDead();
        }
        log.warn("Workflow Outbox 死信已放弃 tenantId={} eventId={}", tenantId, eventId);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId()));
    }

    /** 更新未命中：事件不存在或当前不是死信（含跨租户），一律 409 拒绝，不提供强制操作。 */
    private ResponseEntity<ApiResponse<Void>> notDead() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_DEAD", traceId()));
    }

    private Instant currentInstant() {
        Clock outboxClock = clock.getIfAvailable();
        return outboxClock == null ? Instant.now() : outboxClock.instant();
    }

    private static int clampLimit(int limit) {
        if (limit < 1) {
            return 1;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private static long parseId(String raw) {
        try {
            long parsed = Long.parseLong(raw.trim());
            if (parsed > 0) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Fall through to the shared validation message.
        }
        throw new IllegalArgumentException("outboxEventId must be a positive integer");
    }

    private static String traceId() {
        return UUID.randomUUID().toString();
    }

    public record WorkflowOutboxEventResponse(
            String id,
            String tenantId,
            String processInstanceId,
            String businessKey,
            String finalStatus,
            String deliveryStatus,
            int retryCount,
            String lastError,
            String createdAt,
            String updatedAt) {

        static WorkflowOutboxEventResponse from(WorkflowCallbackOutbox outbox) {
            return new WorkflowOutboxEventResponse(
                    String.valueOf(outbox.id()),
                    String.valueOf(outbox.tenantId()),
                    outbox.processInstanceId(),
                    outbox.businessKey(),
                    outbox.finalStatus(),
                    outbox.deliveryStatus(),
                    outbox.retryCount(),
                    outbox.lastError(),
                    outbox.createdAt() == null ? null : outbox.createdAt().toString(),
                    outbox.updatedAt() == null ? null : outbox.updatedAt().toString());
        }
    }
}
