package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.service.WebAuthnPasskeyUseCase;
import cc.ivera.iam.auth.domain.model.WebAuthnCredential;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/webauthn")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class WebAuthnController {

    private final WebAuthnPasskeyUseCase webAuthnPasskeyUseCase;

    public WebAuthnController(WebAuthnPasskeyUseCase webAuthnPasskeyUseCase) {
        this.webAuthnPasskeyUseCase = webAuthnPasskeyUseCase;
    }

    @PostMapping("/register/options")
    public ResponseEntity<ApiResponse<WebAuthnPasskeyUseCase.RegistrationOptions>> createRegistrationOptions(
            @Valid @RequestBody RegistrationOptionsRequest request,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, request.tenantId());
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, request.userId());
        WebAuthnPasskeyUseCase.RegistrationOptions options = webAuthnPasskeyUseCase.createRegistrationOptions(
                tenantId,
                userId,
                request.username(),
                request.rpId());
        return ResponseEntity.ok(ApiResponse.ok(options, traceId));
    }

    @PostMapping("/register/verify")
    public ResponseEntity<ApiResponse<CredentialSummaryDto>> verifyRegistration(
            @Valid @RequestBody RegistrationVerifyRequest request,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, request.tenantId());
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, request.userId());
        try {
            WebAuthnCredential credential = webAuthnPasskeyUseCase.verifyRegistration(
                    tenantId,
                    userId,
                    request.challengeId(),
                    request.credentialId(),
                    request.publicKeyCose(),
                    request.signCount() == null ? 0L : request.signCount(),
                    request.aaguid(),
                    request.transports(),
                    request.deviceName());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.ok(CredentialSummaryDto.from(credential), traceId));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("IAM_WEBAUTHN_REGISTRATION_FAILED", traceId));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("IAM_WEBAUTHN_CREDENTIAL_EXISTS", traceId));
        }
    }

    @PostMapping("/login/options")
    public ResponseEntity<ApiResponse<WebAuthnPasskeyUseCase.AuthenticationOptions>> createAuthenticationOptions(
            @Valid @RequestBody AuthenticationOptionsRequest request) {
        String traceId = UUID.randomUUID().toString();
        // DEF-118: Never expose another user's credentialIds on unauthenticated login/options (use discoverable passkeys).
        WebAuthnPasskeyUseCase.AuthenticationOptions options = webAuthnPasskeyUseCase.createAuthenticationOptions(
                request.tenantId(),
                null,
                request.username(),
                request.rpId());
        return ResponseEntity.ok(ApiResponse.ok(options, traceId));
    }

    @PostMapping("/login/verify")
    public ResponseEntity<ApiResponse<WebAuthnPasskeyUseCase.AuthenticationVerifyResult>> verifyAuthentication(
            @Valid @RequestBody AuthenticationVerifyRequest request) {
        String traceId = UUID.randomUUID().toString();
        try {
            WebAuthnPasskeyUseCase.AuthenticationVerifyResult result = webAuthnPasskeyUseCase.verifyAuthentication(
                    request.tenantId(),
                    request.challengeId(),
                    request.credentialId(),
                    request.signCount() == null ? 0L : request.signCount(),
                    request.clientDataJsonB64(),
                    request.signatureB64(),
                    request.authenticatorDataB64());
            return ResponseEntity.ok(ApiResponse.ok(result, traceId));
        } catch (SecurityException ex) {
            String code = ex.getMessage() != null && ex.getMessage().contains("IAM_WEBAUTHN_CLONE_DETECTED")
                    ? "IAM_WEBAUTHN_CLONE_DETECTED"
                    : "IAM_WEBAUTHN_AUTHENTICATION_FAILED";
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(code, traceId));
        }
    }

    @GetMapping("/credentials")
    public ResponseEntity<ApiResponse<List<CredentialSummaryDto>>> listCredentials(
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) Long userId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long trustedTenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, tenantId);
        long trustedUserId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, userId);
        List<CredentialSummaryDto> list = webAuthnPasskeyUseCase
                .listCredentials(trustedTenantId, trustedUserId).stream()
                .map(CredentialSummaryDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(list, traceId));
    }

    @DeleteMapping("/credentials/{id}")
    public ResponseEntity<ApiResponse<Void>> revokeCredential(
            @PathVariable Long id,
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) Long userId,
            HttpServletRequest httpRequest) {
        String traceId = UUID.randomUUID().toString();
        long trustedTenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, tenantId);
        long trustedUserId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, userId);
        webAuthnPasskeyUseCase.revokeCredential(trustedTenantId, trustedUserId, id);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ApiResponse<Void>> handleSecurityException(SecurityException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("IAM_WEBAUTHN_FORBIDDEN", UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", UUID.randomUUID().toString()));
    }

    public record RegistrationOptionsRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotBlank String username,
            String rpId) {
    }

    public record RegistrationVerifyRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotBlank String challengeId,
            @NotBlank String credentialId,
            @NotBlank String publicKeyCose,
            Long signCount,
            String aaguid,
            String transports,
            String deviceName) {
    }

    public record AuthenticationOptionsRequest(
            @NotNull Long tenantId,
            Long userId,
            String username,
            String rpId) {
    }

    public record AuthenticationVerifyRequest(
            @NotNull Long tenantId,
            @NotBlank String challengeId,
            @NotBlank String credentialId,
            Long signCount,
            @NotBlank String clientDataJsonB64,
            @NotBlank String signatureB64,
            String authenticatorDataB64) {
    }

    public record CredentialSummaryDto(
            String id,
            String tenantId,
            String userId,
            String credentialId,
            @NumericLong long signCount,
            String aaguid,
            String transports,
            String deviceName,
            String status,
            Instant createdAt,
            Instant lastUsedAt) {

        public static CredentialSummaryDto from(WebAuthnCredential c) {
            return new CredentialSummaryDto(
                    Long.toUnsignedString(c.id()),
                    Long.toUnsignedString(c.tenantId()),
                    Long.toUnsignedString(c.userId()),
                    c.credentialId(),
                    c.signCount(),
                    c.aaguid(),
                    c.transports(),
                    c.deviceName(),
                    c.status().name(),
                    c.createdAt(),
                    c.lastUsedAt());
        }
    }
}
