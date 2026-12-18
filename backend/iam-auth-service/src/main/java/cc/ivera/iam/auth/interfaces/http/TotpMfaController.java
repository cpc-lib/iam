package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.service.ManageTotpMfaUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * DEF-169 Phase 1: Self-service RFC 6238 TOTP Authenticator MFA endpoints.
 */
@RestController
@RequestMapping("/api/v1/auth/mfa/totp")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class TotpMfaController {

    private final ManageTotpMfaUseCase totpMfaUseCase;

    public TotpMfaController(ManageTotpMfaUseCase totpMfaUseCase) {
        this.totpMfaUseCase = Objects.requireNonNull(totpMfaUseCase);
    }

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<TotpStatusDto>> status(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var st = totpMfaUseCase.getStatus(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok(TotpStatusDto.from(st), UUID.randomUUID().toString()));
    }

    @PostMapping("/enroll")
    public ResponseEntity<ApiResponse<TotpEnrollResponse>> enroll(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestBody(required = false) EnrollRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var enrolled = totpMfaUseCase.enroll(tenantId, userId, body == null ? null : body.accountLabel());
        return ResponseEntity.ok(ApiResponse.ok(
                new TotpEnrollResponse(
                        enrolled.secretBase32(),
                        enrolled.otpauthUri(),
                        enrolled.issuer(),
                        enrolled.periodSeconds()),
                UUID.randomUUID().toString()));
    }

    @PostMapping("/verify-enable")
    public ResponseEntity<ApiResponse<TotpStatusDto>> verifyAndEnable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody TotpCodeRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var st = totpMfaUseCase.verifyAndEnable(tenantId, userId, body.code());
        return ResponseEntity.ok(ApiResponse.ok(TotpStatusDto.from(st), UUID.randomUUID().toString()));
    }

    @PostMapping("/disable")
    public ResponseEntity<ApiResponse<TotpStatusDto>> disable(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody TotpCodeRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var st = totpMfaUseCase.disable(tenantId, userId, body.code());
        return ResponseEntity.ok(ApiResponse.ok(TotpStatusDto.from(st), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleConflict(IllegalStateException exception) {
        String code = (exception.getMessage() != null && exception.getMessage().contains("IAM_TOTP_ALREADY_ACTIVE"))
                ? "IAM_TOTP_ALREADY_ACTIVE"
                : "IAM_INVALID_STATE";
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(code, UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", UUID.randomUUID().toString()));
    }

    public record EnrollRequest(@Size(max = 128) String accountLabel) {
    }

    public record TotpCodeRequest(@NotBlank @Size(min = 6, max = 10) String code) {
    }

    public record TotpStatusDto(boolean enabled, String status, Instant enrolledAt, Instant verifiedAt) {
        static TotpStatusDto from(ManageTotpMfaUseCase.TotpStatus s) {
            return new TotpStatusDto(s.enabled(), s.status(), s.enrolledAt(), s.verifiedAt());
        }
    }

    public record TotpEnrollResponse(
            String secretBase32,
            String otpauthUri,
            String issuer,
            long periodSeconds) {
    }
}
