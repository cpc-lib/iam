package com.enterprise.iam.sharing.interfaces.rest;

import com.enterprise.iam.sharing.application.command.CreateShareCommand;
import com.enterprise.iam.sharing.application.model.CreateShareResult;
import com.enterprise.iam.sharing.application.service.CreateShareUseCase;
import com.enterprise.iam.sharing.domain.model.ShareTargetType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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

    public InternalShareController(CreateShareUseCase createShareUseCase, Clock clock) {
        this.createShareUseCase = Objects.requireNonNull(createShareUseCase);
        this.clock = Objects.requireNonNull(clock);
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

    public record GrantApprovalShareRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotNull Long resourceId,
            Integer durationHours) {
    }
}
