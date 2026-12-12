package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.outbox.OutboxAdminProperties;
import cc.ivera.iam.outbox.OutboxAdminRepository;
import cc.ivera.iam.outbox.OutboxAdminUnavailableException;
import cc.ivera.iam.outbox.OutboxBudgetGrantOutcome;
import cc.ivera.iam.outbox.OutboxDiscardOutcome;
import cc.ivera.iam.outbox.OutboxEventView;
import cc.ivera.iam.outbox.OutboxReplayOutcome;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.sharing.interfaces.rest.dto.OutboxBudgetGrantRequest;
import cc.ivera.iam.sharing.interfaces.rest.dto.OutboxDiscardRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 人工介入入口：查看本租户投递失败的 Outbox 事件（{@code DEAD}）并手动重投。
 *
 * <p>与 {@code iam-auth-service} 的同名端点语义完全一致（同一 starter 实现）：
 * 只有 {@code DEAD} 可重投、人工重投受预算熔断（默认 3 次）、租户取自可信委托上下文；
 * 预算耗尽但根因已修时，持 {@code outbox-event:grant-budget} 的运维可显式追加额度；
 * 追加到顶仍失败时，持 {@code outbox-event:discard} 的运维可把事件置为终态 {@code DISCARDED}。</p>
 */
@RestController
@RequestMapping("/admin/v1/sharing/outbox-events")
public class OutboxAdminController {

    private static final Logger log = LoggerFactory.getLogger(OutboxAdminController.class);

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    private static final int DEFAULT_MAX_MANUAL_REPLAYS = 3;
    private static final int DEFAULT_MAX_GRANT_PER_REQUEST = 5;
    private static final int DEFAULT_MAX_TOTAL_GRANTED_BUDGET = 20;

    private final ObjectProvider<OutboxAdminRepository> outboxAdminRepository;
    private final ObjectProvider<Clock> clock;
    private final ObjectProvider<OutboxAdminProperties> adminProperties;

    public OutboxAdminController(
            ObjectProvider<OutboxAdminRepository> outboxAdminRepository,
            @Qualifier("iamOutboxClock") ObjectProvider<Clock> clock,
            ObjectProvider<OutboxAdminProperties> adminProperties) {
        this.outboxAdminRepository = outboxAdminRepository;
        this.clock = clock;
        this.adminProperties = adminProperties;
    }

    @GetMapping
    @RequirePermission(resource = "outbox-event", operation = "read")
    public ResponseEntity<ApiResponse<List<OutboxEventView>>> listDeadEvents(
            @RequestParam(value = "limit", required = false, defaultValue = "" + DEFAULT_LIMIT) int limit,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<OutboxEventView> data = repository().findDead(tenantId, clampLimit(limit)).stream()
                .map(OutboxEventView::from)
                .toList();
        return ResponseEntity.ok(new ApiResponse<>(true, "OK", data, traceId()));
    }

    @PostMapping("/{outboxEventId}/replay")
    @RequirePermission(resource = "outbox-event", operation = "replay")
    public ResponseEntity<ApiResponse<OutboxEventView>> replay(
            @PathVariable("outboxEventId") String outboxEventId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long eventId = parseId(outboxEventId);
        OutboxAdminRepository repository = repository();
        OutboxReplayOutcome outcome = repository.replay(
                tenantId, eventId, currentInstant(), maxManualReplays());

        return switch (outcome) {
            case REPLAYED -> ResponseEntity.ok(new ApiResponse<>(
                    true,
                    "OK",
                    repository.findById(tenantId, eventId)
                            .map(OutboxEventView::from)
                            .orElse(null),
                    traceId()));
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_FOUND", null, traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_DEAD", null, traceId()));
            case BUDGET_EXHAUSTED -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED", null, traceId()));
        };
    }

    /** 受控追加人工重投额度，语义同 auth 版端点（更高权限 + 单次/单事件上限 + reason 留痕）。 */
    @PostMapping("/{outboxEventId}/budget-grant")
    @RequirePermission(resource = "outbox-event", operation = "grant-budget")
    public ResponseEntity<ApiResponse<OutboxEventView>> grantBudget(
            @PathVariable("outboxEventId") String outboxEventId,
            @Valid @RequestBody OutboxBudgetGrantRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long eventId = parseId(outboxEventId);
        int maxGrantPerRequest = maxGrantPerRequest();
        if (request.grantedReplays() > maxGrantPerRequest) {
            throw new IllegalArgumentException(
                    "grantedReplays must not exceed " + maxGrantPerRequest);
        }

        OutboxAdminRepository repository = repository();
        OutboxBudgetGrantOutcome outcome = repository.grantBudget(
                tenantId, eventId, request.grantedReplays(), maxTotalGrantedBudget());

        return switch (outcome) {
            case GRANTED -> {
                log.warn("Outbox 人工重投额度追加成功 tenantId={} eventId={} granted={} reason={}",
                        tenantId, eventId, request.grantedReplays(), request.reason());
                yield ResponseEntity.ok(new ApiResponse<>(
                        true,
                        "OK",
                        repository.findById(tenantId, eventId)
                                .map(OutboxEventView::from)
                                .orElse(null),
                        traceId()));
            }
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_FOUND", null, traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_DEAD", null, traceId()));
            case CAP_EXCEEDED -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED", null, traceId()));
        };
    }

    /** 放弃死信事件（终态），语义同 auth 版端点：不删行、留审计、业务侧人工补偿。 */
    @PostMapping("/{outboxEventId}/discard")
    @RequirePermission(resource = "outbox-event", operation = "discard")
    public ResponseEntity<ApiResponse<OutboxEventView>> discard(
            @PathVariable("outboxEventId") String outboxEventId,
            @Valid @RequestBody OutboxDiscardRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long eventId = parseId(outboxEventId);

        OutboxAdminRepository repository = repository();
        OutboxDiscardOutcome outcome = repository.discard(tenantId, eventId);

        return switch (outcome) {
            case DISCARDED -> {
                log.warn("Outbox 死信事件已放弃 tenantId={} eventId={} reason={}",
                        tenantId, eventId, request.reason());
                yield ResponseEntity.ok(new ApiResponse<>(
                        true,
                        "OK",
                        repository.findById(tenantId, eventId)
                                .map(OutboxEventView::from)
                                .orElse(null),
                        traceId()));
            }
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_FOUND", null, traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ApiResponse<>(false, "IAM_OUTBOX_EVENT_NOT_DEAD", null, traceId()));
        };
    }

    private OutboxAdminRepository repository() {
        OutboxAdminRepository repository = outboxAdminRepository.getIfAvailable();
        if (repository == null) {
            throw new OutboxAdminUnavailableException();
        }
        return repository;
    }

    private int maxManualReplays() {
        OutboxAdminProperties properties = adminProperties.getIfAvailable();
        return properties == null ? DEFAULT_MAX_MANUAL_REPLAYS : properties.getMaxManualReplays();
    }

    private int maxGrantPerRequest() {
        OutboxAdminProperties properties = adminProperties.getIfAvailable();
        return properties == null
                ? DEFAULT_MAX_GRANT_PER_REQUEST
                : properties.getMaxGrantPerRequest();
    }

    private int maxTotalGrantedBudget() {
        OutboxAdminProperties properties = adminProperties.getIfAvailable();
        return properties == null
                ? DEFAULT_MAX_TOTAL_GRANTED_BUDGET
                : properties.getMaxTotalGrantedBudget();
    }

    private Instant currentInstant() {
        Clock outboxClock = clock.getIfAvailable();
        return outboxClock == null ? Instant.now() : outboxClock.instant();
    }

    @ExceptionHandler(OutboxAdminUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnavailable(OutboxAdminUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiResponse<>(false, exception.getMessage(), null, traceId()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiResponse<>(false, exception.errorCode(), null, traceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(new ApiResponse<>(false, "IAM_INVALID_REQUEST", null, traceId()));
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
}
