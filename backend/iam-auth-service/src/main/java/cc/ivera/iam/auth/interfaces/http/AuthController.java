package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.command.LoginCommand;
import cc.ivera.iam.auth.application.command.RefreshRotationCommand;
import cc.ivera.iam.auth.application.command.ChangePasswordCommand;
import cc.ivera.iam.auth.application.model.IssuedLoginSession;
import cc.ivera.iam.auth.application.model.LoginResult;
import cc.ivera.iam.auth.application.model.RefreshRotationResult;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.auth.application.port.out.RefreshTokenRotator;
import cc.ivera.iam.auth.application.port.in.ChangePasswordUseCase;
import cc.ivera.iam.auth.application.port.out.LoginDeliveryConfirmer;
import cc.ivera.iam.auth.application.port.out.SessionRevoker;
import cc.ivera.iam.auth.application.service.AuthenticateLoginUseCase;
import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.interfaces.http.dto.AuthResponse;
import cc.ivera.iam.auth.interfaces.http.dto.ChangePasswordRequest;
import cc.ivera.iam.auth.interfaces.http.dto.LoginRequest;
import cc.ivera.iam.auth.interfaces.http.dto.LoginDeliveryConfirmationRequest;
import cc.ivera.iam.auth.interfaces.http.dto.LoginResponse;
import cc.ivera.iam.auth.interfaces.http.dto.RefreshResponse;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.observability.metrics.IamSecurityMetrics;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class AuthController {

    private static final String REFRESH_COOKIE_NAME = "IAM_REFRESH";
    private static final String NO_STORE = "no-store";

    private final AuthenticateLoginUseCase authenticateLoginUseCase;
    private final RefreshTokenRotator refreshTokenRotator;
    private final SessionRevoker sessionRevoker;
    private final LoginDeliveryConfirmer loginDeliveryConfirmer;
    private final ChangePasswordUseCase changePasswordUseCase;
    private final IamSecurityMetrics securityMetrics;
    private boolean cookieSecure = true;
    private String cookieSameSite = "Strict";

    @Value("${iam.auth.cookie.secure:true}")
    void setCookieSecure(boolean cookieSecure) {
        this.cookieSecure = cookieSecure;
    }

    @Value("${iam.auth.cookie.same-site:Strict}")
    void setCookieSameSite(String cookieSameSite) {
        this.cookieSameSite = (cookieSameSite == null || cookieSameSite.isBlank()) ? "Strict" : cookieSameSite.trim();
    }

    public AuthController(
            AuthenticateLoginUseCase authenticateLoginUseCase,
            RefreshTokenRotator refreshTokenRotator,
            SessionRevoker sessionRevoker,
            LoginDeliveryConfirmer loginDeliveryConfirmer,
            ChangePasswordUseCase changePasswordUseCase) {
        this(authenticateLoginUseCase, refreshTokenRotator, sessionRevoker,
                loginDeliveryConfirmer, changePasswordUseCase, (IamSecurityMetrics) null);
    }

    @Autowired
    public AuthController(
            AuthenticateLoginUseCase authenticateLoginUseCase,
            RefreshTokenRotator refreshTokenRotator,
            SessionRevoker sessionRevoker,
            LoginDeliveryConfirmer loginDeliveryConfirmer,
            ChangePasswordUseCase changePasswordUseCase,
            ObjectProvider<IamSecurityMetrics> securityMetricsProvider) {
        this(authenticateLoginUseCase, refreshTokenRotator, sessionRevoker,
                loginDeliveryConfirmer, changePasswordUseCase,
                securityMetricsProvider == null ? null : securityMetricsProvider.getIfAvailable());
    }

    public AuthController(
            AuthenticateLoginUseCase authenticateLoginUseCase,
            RefreshTokenRotator refreshTokenRotator,
            SessionRevoker sessionRevoker,
            LoginDeliveryConfirmer loginDeliveryConfirmer,
            ChangePasswordUseCase changePasswordUseCase,
            IamSecurityMetrics securityMetrics) {
        this.authenticateLoginUseCase = authenticateLoginUseCase;
        this.refreshTokenRotator = refreshTokenRotator;
        this.sessionRevoker = sessionRevoker;
        this.loginDeliveryConfirmer = loginDeliveryConfirmer;
        this.changePasswordUseCase = changePasswordUseCase;
        this.securityMetrics = securityMetrics;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        char[] password = request.password().toCharArray();
        try {
            LoginCommand command = new LoginCommand(
                    request.tenantCode(),
                    IdentityType.valueOf(request.identityType().name()),
                    request.identity(),
                    password,
                    traceId,
                    request.totpCode());
            LoginResult result = authenticateLoginUseCase.authenticate(command);
            if (!result.authenticated()) {
                recordLoginOutcome(result.publicCode());
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                        .header(HttpHeaders.PRAGMA, "no-cache")
                        .body(new AuthResponse<>(false, result.publicCode(), null, traceId));
            }
            recordLoginOutcome("SUCCESS");

            IssuedLoginSession session = result.issuedSession().orElseThrow();
            SensitiveRefreshToken refreshToken = session.refreshToken();
            try {
                char[] refreshValue = refreshToken.copyValue();
                try {
                    ResponseCookie cookie = buildRefreshCookie(new String(refreshValue), -1L);
                    LoginResponse response = LoginResponse.fromSession(
                            session.accessToken(),
                            session.expiresIn(),
                            session.sessionId(),
                            session.userId(),
                            session.tenantId(),
                            result.passwordResetRequired());
                    return ResponseEntity.ok()
                            .header(HttpHeaders.SET_COOKIE, cookie.toString())
                            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                            .header(HttpHeaders.PRAGMA, "no-cache")
                            .body(AuthResponse.ok(response, traceId));
                } finally {
                    java.util.Arrays.fill(refreshValue, '\0');
                }
            } finally {
                refreshToken.destroy();
            }
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse<RefreshResponse>> refresh(HttpServletRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        String refreshToken = extractRefreshCookie(request);
        if (refreshToken == null) {
            recordRefreshOutcome("MISSING_COOKIE");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .body(new AuthResponse<>(false, "IAM_AUTHENTICATION_FAILED", null, traceId));
        }
        char[] tokenChars = refreshToken.toCharArray();
        try {
            RefreshRotationCommand command = new RefreshRotationCommand(tokenChars, traceId);
            try {
                RefreshRotationResult result = refreshTokenRotator.rotate(command);
                if (!result.rotated()) {
                    recordRefreshOutcome(result.publicCode());
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                            .header(HttpHeaders.PRAGMA, "no-cache")
                            .body(new AuthResponse<>(false, result.publicCode(), null, traceId));
                }
                recordRefreshOutcome("SUCCESS");
                IssuedLoginSession session = result.session();
                SensitiveRefreshToken newRefreshToken = session.refreshToken();
                try {
                    char[] refreshValue = newRefreshToken.copyValue();
                    try {
                        ResponseCookie cookie = buildRefreshCookie(new String(refreshValue), -1L);
                        RefreshResponse response = RefreshResponse.fromSession(
                                session.accessToken(),
                                session.expiresIn(),
                                session.sessionId());
                        return ResponseEntity.ok()
                                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                                .header(HttpHeaders.PRAGMA, "no-cache")
                                .body(AuthResponse.ok(response, traceId));
                    } finally {
                        java.util.Arrays.fill(refreshValue, '\0');
                    }
                } finally {
                    newRefreshToken.destroy();
                }
            } finally {
                command.destroy();
            }
        } finally {
            java.util.Arrays.fill(tokenChars, '\0');
        }
    }

    @PostMapping("/login-deliveries/confirm")
    public ResponseEntity<?> confirmLoginDelivery(
            @Valid @RequestBody LoginDeliveryConfirmationRequest request,
            HttpServletRequest servletRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedSessionId = TrustedRequestContextResolver.resolveSessionId(servletRequest, request.sessionId());
        String refreshToken = extractRefreshCookie(servletRequest);
        if (refreshToken == null) {
            return deliveryConfirmationRejected(traceId);
        }
        char[] tokenChars = refreshToken.toCharArray();
        SensitiveRefreshToken sensitiveToken = null;
        try {
            try {
                sensitiveToken = new SensitiveRefreshToken(tokenChars);
            } catch (IllegalArgumentException exception) {
                return deliveryConfirmationRejected(traceId);
            }
            if (!loginDeliveryConfirmer.confirm(resolvedSessionId, sensitiveToken)) {
                return deliveryConfirmationRejected(traceId);
            }
            return ResponseEntity.noContent()
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .build();
        } finally {
            java.util.Arrays.fill(tokenChars, '\0');
            if (sensitiveToken != null) {
                sensitiveToken.destroy();
            }
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(value = "X-Session-Id", required = false) Long sessionId) {
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(request, tenantId);
        long resolvedSessionId = TrustedRequestContextResolver.resolveSessionId(request, sessionId);
        sessionRevoker.revokeSession(resolvedTenantId, resolvedSessionId);
        ResponseCookie clearCookie = buildRefreshCookie("", 0L);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie.toString())
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .build();
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<AuthResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(false, exception.errorCode(), null, TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<AuthResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(false, "IAM_INVALID_REQUEST", null, TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/password/change")
    public ResponseEntity<?> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest servletRequest) {
        TrustedRequestContext trustedContext = trustedContext(servletRequest);
        String traceId = trustedContext == null
                ? TraceContextConstants.currentTraceId()
                : trustedContext.requestId();
        String refreshToken = extractRefreshCookie(servletRequest);
        if (trustedContext == null
                || refreshToken == null
                || request.currentPassword().isEmpty()) {
            return passwordChangeRejected(traceId);
        }
        if (request.newPassword().isEmpty()
                || request.newPassword().length() > 512) {
            return passwordPolicyViolation(traceId);
        }
        if (request.currentPassword().length() > 512) {
            return passwordChangeRejected(traceId);
        }

        char[] refreshChars = refreshToken.toCharArray();
        char[] currentPassword = request.currentPassword().toCharArray();
        char[] newPassword = request.newPassword().toCharArray();
        ChangePasswordCommand command = null;
        try {
            try {
                command = new ChangePasswordCommand(
                        refreshChars,
                        currentPassword,
                        newPassword,
                        trustedContext.tenantId(),
                        trustedContext.subjectId(),
                        trustedContext.sessionId(),
                        traceId);
            } catch (IllegalArgumentException exception) {
                return passwordChangeRejected(traceId);
            }
            changePasswordUseCase.changePassword(command);
            return ResponseEntity.noContent()
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .build();
        } finally {
            java.util.Arrays.fill(refreshChars, '\0');
            java.util.Arrays.fill(currentPassword, '\0');
            java.util.Arrays.fill(newPassword, '\0');
            if (command != null) {
                command.destroy();
            }
        }
    }

    private ResponseEntity<AuthResponse<Void>> deliveryConfirmationRejected(String traceId) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(
                        false, "IAM_AUTH_LOGIN_DELIVERY_INVALID", null, traceId));
    }

    private ResponseEntity<AuthResponse<Void>> passwordChangeRejected(String traceId) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(
                        false, "IAM_AUTH_PASSWORD_CHANGE_REJECTED", null, traceId));
    }

    private ResponseEntity<AuthResponse<Void>> passwordPolicyViolation(String traceId) {
        return ResponseEntity.unprocessableEntity()
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(
                        false, "IAM_AUTH_PASSWORD_POLICY_VIOLATION", null, traceId));
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (REFRESH_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private TrustedRequestContext trustedContext(HttpServletRequest request) {
        Object value = request.getAttribute(TrustedRequestContext.class.getName());
        return value instanceof TrustedRequestContext context ? context : null;
    }

    private ResponseCookie buildRefreshCookie(String value, long maxAgeSeconds) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .path("/api/v1/auth")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite);
        if (maxAgeSeconds >= 0) {
            builder.maxAge(maxAgeSeconds);
        }
        return builder.build();
    }

    private void recordLoginOutcome(String outcome) {
        if (securityMetrics != null) {
            securityMetrics.recordAuthAttempt(outcome);
        }
    }

    private void recordRefreshOutcome(String outcome) {
        if (securityMetrics != null) {
            securityMetrics.recordRefreshAttempt(outcome);
        }
    }
}
