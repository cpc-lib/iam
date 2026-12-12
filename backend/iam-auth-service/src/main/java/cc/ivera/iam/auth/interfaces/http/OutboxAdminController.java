package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.auth.interfaces.http.dto.OutboxBudgetGrantRequest;
import cc.ivera.iam.auth.interfaces.http.dto.OutboxDiscardRequest;
import cc.ivera.iam.outbox.DeadOutboxRecord;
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
 * <p>重投把事件从 {@code DEAD} 置回 {@code PENDING} 并把重试计数归零，由 Outbox relay
 * 按正常节奏重新投递。三条硬约束：</p>
 * <ol>
 *   <li>只有 {@code DEAD} 可重投：{@code PENDING}/{@code CLAIMED} 归 relay 所有，
 *       强制重发会与租约（claim lease）抢同一行，因此返回 409 而不放行。</li>
 *   <li>人工重投有预算（{@code iam.outbox.admin.max-manual-replays}，默认 3）：
 *       根因（下游不可达 / schema 不兼容）未修时，重复重投只会再烧一轮 relay 重试，
 *       预算耗尽后返回 409，强制先修根因。</li>
 *   <li>根因已修但预算已耗尽时，持更高权限 {@code outbox-event:grant-budget} 的运维可通过
 *       {@code POST .../{id}/budget-grant} 显式追加额度（单次与单事件均有上限，
 *       {@code manual_replay_count} 不清零以保留审计），不再需要 DBA 手工改库。</li>
 *   <li>追加额度到顶仍反复失败时，说明重投无法修复：持 {@code outbox-event:discard} 的运维
 *       调用 {@code POST .../{id}/discard} 把事件置为终态 {@code DISCARDED}（不删行、留审计），
 *       改由人工补偿业务数据，避免事件永久卡在 {@code DEAD} 且无法处置。</li>
 *   <li>租户一律取自可信委托上下文，跨租户伪造返回 403。</li>
 * </ol>
 */
@RestController
@RequestMapping("/admin/v1/auth/outbox-events")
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
        return ResponseEntity.ok(ApiResponse.ok(data, traceId()));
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
            case REPLAYED -> ResponseEntity.ok(ApiResponse.ok(
                    repository.findById(tenantId, eventId)
                            .map(OutboxEventView::from)
                            .orElse(null),
                    traceId()));
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_FOUND", traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_DEAD", traceId()));
            case BUDGET_EXHAUSTED -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED", traceId()));
        };
    }

    /**
     * 受控追加人工重投额度：根因已修复但基础预算耗尽时的正式出口，替代 DBA 手工改库。
     *
     * <p>权限比重投更高（{@code outbox-event:grant-budget}），单次追加量受
     * {@code iam.outbox.admin.max-grant-per-request} 约束，单事件累计追加量受
     * {@code iam.outbox.admin.max-total-granted-budget} 约束；{@code reason} 必填并落服务日志，
     * 库内以 {@code last_error_code = MANUAL_REPLAY_BUDGET_GRANTED} 留痕。</p>
     */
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
                yield ResponseEntity.ok(ApiResponse.ok(
                        repository.findById(tenantId, eventId)
                                .map(OutboxEventView::from)
                                .orElse(null),
                        traceId()));
            }
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_FOUND", traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_DEAD", traceId()));
            case CAP_EXCEEDED -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED", traceId()));
        };
    }

    /**
     * 放弃死信事件：重投已无法修复（追加额度到顶且根因不可恢复）时的终态出口。
     *
     * <p>事件被置为 {@code DISCARDED} 而非删除，保留 payload 与失败原因供审计；
     * 业务数据必须由人工补偿（离线补数/对账），前端会强制填写原因与二次确认。</p>
     */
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
                yield ResponseEntity.ok(ApiResponse.ok(
                        repository.findById(tenantId, eventId)
                                .map(OutboxEventView::from)
                                .orElse(null),
                        traceId()));
            }
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_FOUND", traceId()));
            case NOT_DEAD -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_OUTBOX_EVENT_NOT_DEAD", traceId()));
        };
    }

    private OutboxAdminRepository repository() {        OutboxAdminRepository repository = outboxAdminRepository.getIfAvailable();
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
                .body(ApiResponse.error(exception.getMessage(), traceId()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), traceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", traceId()));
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
