package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.query.DeadLetterQuery;
import cc.ivera.iam.audit.application.service.DiscardDeadLetterUseCase;
import cc.ivera.iam.audit.application.service.ListDeadLettersUseCase;
import cc.ivera.iam.audit.application.service.ReplayDeadLetterUseCase;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.audit.interfaces.rest.dto.DeadLetterDecisionRequest;
import cc.ivera.iam.audit.interfaces.rest.dto.DeadLetterDetailResponse;
import cc.ivera.iam.audit.interfaces.rest.dto.DeadLetterResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * Manual intervention console for dead-lettered MQ messages (spec §14.2.4).
 *
 * <p>Every write operation requires an explicit permission code, resolves the tenant
 * and operator from the trusted delegation context (never from client payloads) and is
 * Fail-Closed: unknown state, missing routing metadata or an unreachable exchange all
 * leave the ledger record {@code PENDING} instead of pretending success.</p>
 */
@RestController
@RequestMapping
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
public class DeadLetterController {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final ListDeadLettersUseCase listDeadLettersUseCase;
    private final ReplayDeadLetterUseCase replayDeadLetterUseCase;
    private final DiscardDeadLetterUseCase discardDeadLetterUseCase;

    public DeadLetterController(
            ListDeadLettersUseCase listDeadLettersUseCase,
            ReplayDeadLetterUseCase replayDeadLetterUseCase,
            DiscardDeadLetterUseCase discardDeadLetterUseCase) {
        this.listDeadLettersUseCase = listDeadLettersUseCase;
        this.replayDeadLetterUseCase = replayDeadLetterUseCase;
        this.discardDeadLetterUseCase = discardDeadLetterUseCase;
    }

    @GetMapping("/admin/v1/audit/dead-letters")
    @RequirePermission(resource = "mq-dead-letter", operation = "read")
    public ResponseEntity<ApiResponse<List<DeadLetterResponse>>> list(
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "queueName", required = false) String queueName,
            @RequestParam(value = "limit", required = false, defaultValue = "" + DEFAULT_LIMIT) int limit,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        var query = new DeadLetterQuery(
                tenantId,
                normalizeStatus(status),
                queueName,
                clampLimit(limit));
        List<DeadLetterResponse> data = listDeadLettersUseCase.list(query).stream()
                .map(DeadLetterResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(data, TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/admin/v1/audit/dead-letters/{deadLetterId}")
    @RequirePermission(resource = "mq-dead-letter", operation = "read")
    public ResponseEntity<ApiResponse<DeadLetterDetailResponse>> detail(
            @PathVariable("deadLetterId") String deadLetterId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        DeadLetterMessage message = listDeadLettersUseCase.get(tenantId, parseId(deadLetterId));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterDetailResponse.from(message), TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/audit/dead-letters/{deadLetterId}/replay")
    @RequirePermission(resource = "mq-dead-letter", operation = "replay")
    public ResponseEntity<ApiResponse<DeadLetterResponse>> replay(
            @PathVariable("deadLetterId") String deadLetterId,
            @Valid @RequestBody(required = false) DeadLetterDecisionRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long operatorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        DeadLetterMessage replayed = replayDeadLetterUseCase.replay(
                tenantId, parseId(deadLetterId), operatorId, note(request));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterResponse.from(replayed), TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/audit/dead-letters/{deadLetterId}/discard")
    @RequirePermission(resource = "mq-dead-letter", operation = "discard")
    public ResponseEntity<ApiResponse<DeadLetterResponse>> discard(
            @PathVariable("deadLetterId") String deadLetterId,
            @Valid @RequestBody(required = false) DeadLetterDecisionRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long operatorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        DeadLetterMessage discarded = discardDeadLetterUseCase.discard(
                tenantId, parseId(deadLetterId), operatorId, note(request));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterResponse.from(discarded), TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/admin/v1/audit/platform-dead-letters")
    @RequirePermission(resource = "mq-dead-letter", operation = "platform-read")
    public ResponseEntity<ApiResponse<List<DeadLetterResponse>>> listPlatform(
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "queueName", required = false) String queueName,
            @RequestParam(value = "limit", required = false, defaultValue = "" + DEFAULT_LIMIT) int limit,
            HttpServletRequest httpRequest) {
        TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        var query = new DeadLetterQuery(
                DeadLetterMessage.SYSTEM_TENANT_ID,
                normalizeStatus(status),
                queueName,
                clampLimit(limit));
        List<DeadLetterResponse> data = listDeadLettersUseCase.list(query).stream()
                .map(DeadLetterResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(data, TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/admin/v1/audit/platform-dead-letters/{deadLetterId}")
    @RequirePermission(resource = "mq-dead-letter", operation = "platform-read")
    public ResponseEntity<ApiResponse<DeadLetterDetailResponse>> detailPlatform(
            @PathVariable("deadLetterId") String deadLetterId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            HttpServletRequest httpRequest) {
        TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        DeadLetterMessage message = listDeadLettersUseCase.get(
                DeadLetterMessage.SYSTEM_TENANT_ID, parseId(deadLetterId));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterDetailResponse.from(message), TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/audit/platform-dead-letters/{deadLetterId}/replay")
    @RequirePermission(resource = "mq-dead-letter", operation = "platform-replay")
    public ResponseEntity<ApiResponse<DeadLetterResponse>> replayPlatform(
            @PathVariable("deadLetterId") String deadLetterId,
            @Valid @RequestBody(required = false) DeadLetterDecisionRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long operatorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        DeadLetterMessage replayed = replayDeadLetterUseCase.replay(
                DeadLetterMessage.SYSTEM_TENANT_ID, parseId(deadLetterId), operatorId, note(request));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterResponse.from(replayed), TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/audit/platform-dead-letters/{deadLetterId}/discard")
    @RequirePermission(resource = "mq-dead-letter", operation = "platform-discard")
    public ResponseEntity<ApiResponse<DeadLetterResponse>> discardPlatform(
            @PathVariable("deadLetterId") String deadLetterId,
            @Valid @RequestBody(required = false) DeadLetterDecisionRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long operatorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        DeadLetterMessage discarded = discardDeadLetterUseCase.discard(
                DeadLetterMessage.SYSTEM_TENANT_ID, parseId(deadLetterId), operatorId, note(request));
        return ResponseEntity.ok(ApiResponse.ok(
                DeadLetterResponse.from(discarded), TraceContextConstants.currentTraceId()));
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return DeadLetterStatus.fromCode(status.trim().toUpperCase(Locale.ROOT)).code();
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
        throw new IllegalArgumentException("deadLetterId must be a positive integer");
    }

    private static String note(DeadLetterDecisionRequest request) {
        if (request == null || request.note() == null || request.note().isBlank()) {
            return null;
        }
        return request.note().trim();
    }
}
