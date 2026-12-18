package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.application.service.ManageUserInvitationUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * DEF-173 ④: Public rate-limited activation endpoint for {@code UserStatus.INVITED} users.
 */
@RestController
@RequestMapping("/api/v1/invitations")
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class InvitationActivationController {

    private final ManageUserInvitationUseCase invitationUseCase;

    public InvitationActivationController(ManageUserInvitationUseCase invitationUseCase) {
        this.invitationUseCase = Objects.requireNonNull(invitationUseCase);
    }

    @PostMapping("/activate")
    public ResponseEntity<ApiResponse<ActivateInvitationResponse>> activate(
            @Valid @RequestBody ActivateInvitationRequest request) {
        var result = invitationUseCase.activate(
                request.tenantCode(), request.token(), request.newPassword());
        return ResponseEntity.ok(ApiResponse.ok(
                new ActivateInvitationResponse(
                        String.valueOf(result.tenantId()),
                        result.tenantCode(),
                        String.valueOf(result.userId()),
                        result.status()),
                UUID.randomUUID().toString()));
    }

    public record ActivateInvitationRequest(
            @NotBlank @Size(max = 64) String tenantCode,
            @NotBlank @Size(max = 256) String token,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {
    }

    public record ActivateInvitationResponse(
            String tenantId,
            String tenantCode,
            String userId,
            String status) {
    }
}
