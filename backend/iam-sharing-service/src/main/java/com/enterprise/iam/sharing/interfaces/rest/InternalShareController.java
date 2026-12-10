package com.enterprise.iam.sharing.interfaces.rest;

import com.enterprise.iam.sharing.application.command.CreateShareCommand;
import com.enterprise.iam.sharing.application.model.CreateShareResult;
import com.enterprise.iam.sharing.application.port.out.ShareRepository;
import com.enterprise.iam.sharing.application.service.CreateShareUseCase;
import com.enterprise.iam.sharing.domain.model.ShareTargetType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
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
 * upon approval of a {@code RESOURCE_SHARE} request (DEF-004).
 */
@RestController
@RequestMapping("/internal/v1/shares")
@ConditionalOnProperty(prefix = "iam.sharing", name = "enabled", havingValue = "true")
public class InternalShareController {

    private final CreateShareUseCase createShareUseCase;
    private final Clock clock;
    private final ShareRepository shareRepository;

    public InternalShareController(CreateShareUseCase createShareUseCase, Clock clock) {
        this(createShareUseCase, clock, (ShareRepository) null);
    }

    @Autowired
    public InternalShareController(
            CreateShareUseCase createShareUseCase,
            Clock clock,
            ObjectProvider<ShareRepository> shareRepositoryProvider) {
        this(createShareUseCase, clock, shareRepositoryProvider == null ? null : shareRepositoryProvider.getIfAvailable());
    }

    public InternalShareController(
            CreateShareUseCase createShareUseCase,
            Clock clock,
            ShareRepository shareRepository) {
        this.createShareUseCase = Objects.requireNonNull(createShareUseCase);
        this.clock = Objects.requireNonNull(clock);
        this.shareRepository = shareRepository;
    }

    @PostMapping("/grant-approval")
    public ResponseEntity<Map<String, Object>> grantApprovalShare(@Valid @RequestBody GrantApprovalShareRequest request) {
        int hours = (request.durationHours() == null || request.durationHours() <= 0) ? 168 : request.durationHours();
        Instant expireAt = clock.instant().plus(Duration.ofHours(hours));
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
                List.of(1L),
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
        int expired = shareRepository == null ? 0 : shareRepository.expireDueShares(clock.instant(), 500);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", Map.of("processed", expired, "converged", expired)));
    }

    public record GrantApprovalShareRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotNull Long resourceId,
            Integer durationHours) {
    }
}
