package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.sharing.application.command.CreateShareCommand;
import cc.ivera.iam.sharing.application.model.CreateShareResult;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.application.service.CreateShareUseCase;
import cc.ivera.iam.sharing.application.service.ReconcileExpiredSharesUseCase;
import cc.ivera.iam.sharing.domain.model.ShareTargetType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Internal resource share execution endpoint invoked by {@code iam-identity-service}
 * upon approval of a {@code RESOURCE_SHARE} request (DEF-004 / DEF-124).
 */
@RestController
@RequestMapping("/internal/v1/shares")
@ConditionalOnProperty(prefix = "iam.sharing", name = "enabled", havingValue = "true")
public class InternalShareController {

    private static final int MAX_APPROVAL_DURATION_HOURS = 8760;

    private final CreateShareUseCase createShareUseCase;
    private final Clock clock;
    private final ShareRepository shareRepository;
    private final ReconcileExpiredSharesUseCase reconcileExpiredSharesUseCase;

    public InternalShareController(CreateShareUseCase createShareUseCase, Clock clock) {
        this(createShareUseCase, clock, (ShareRepository) null, (ReconcileExpiredSharesUseCase) null);
    }

    @Autowired
    public InternalShareController(
            CreateShareUseCase createShareUseCase,
            @Qualifier("sharingClock") Clock clock,
            ObjectProvider<ShareRepository> shareRepositoryProvider,
            ObjectProvider<ReconcileExpiredSharesUseCase> reconcileUseCaseProvider) {
        this(
                createShareUseCase,
                clock,
                shareRepositoryProvider == null ? null : shareRepositoryProvider.getIfAvailable(),
                reconcileUseCaseProvider == null ? null : reconcileUseCaseProvider.getIfAvailable());
    }

    public InternalShareController(
            CreateShareUseCase createShareUseCase,
            Clock clock,
            ShareRepository shareRepository) {
        this(createShareUseCase, clock, shareRepository, null);
    }

    public InternalShareController(
            CreateShareUseCase createShareUseCase,
            Clock clock,
            ShareRepository shareRepository,
            ReconcileExpiredSharesUseCase reconcileExpiredSharesUseCase) {
        this.createShareUseCase = Objects.requireNonNull(createShareUseCase);
        this.clock = Objects.requireNonNull(clock);
        this.shareRepository = shareRepository;
        this.reconcileExpiredSharesUseCase = reconcileExpiredSharesUseCase;
    }

    @PostMapping("/grant-approval")
    public ResponseEntity<Map<String, Object>> grantApprovalShare(@Valid @RequestBody GrantApprovalShareRequest request) {
        int rawHours = (request.durationHours() == null || request.durationHours() <= 0) ? 168 : request.durationHours();
        int hours = Math.min(rawHours, MAX_APPROVAL_DURATION_HOURS);
        Instant expireAt = clock.instant().plus(Duration.ofHours(hours));
        List<Long> operationIds = (request.operationIds() != null && !request.operationIds().isEmpty())
                ? request.operationIds()
                : List.of(1L);
        CreateShareResult result = createShareUseCase.create(new CreateShareCommand(
                request.tenantId(),
                request.resourceId(),
                "approval:" + request.resourceId(),
                ShareTargetType.USER,
                request.userId(),
                request.userId(),
                null,
                false,
                expireAt,
                operationIds,
                List.of(),
                "approval-" + UUID.randomUUID()));
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", Map.of(
                        "shareId", Long.toUnsignedString(result.shareId()),
                        "status", result.status().name())));
    }

    @PostMapping("/reconcile-expired")
    public ResponseEntity<Map<String, Object>> reconcileExpiredShares() {
        int expired = reconcileExpiredSharesUseCase != null
                ? reconcileExpiredSharesUseCase.reconcileBatch(500)
                : (shareRepository == null ? 0 : shareRepository.expireDueShares(clock.instant(), 500));
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", Map.of("processed", expired, "converged", expired)));
    }

    public record GrantApprovalShareRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotNull Long resourceId,
            @Min(1) @Max(8760) Integer durationHours,
            List<Long> operationIds) {

        public GrantApprovalShareRequest(Long tenantId, Long userId, Long resourceId, Integer durationHours) {
            this(tenantId, userId, resourceId, durationHours, null);
        }
    }
}
