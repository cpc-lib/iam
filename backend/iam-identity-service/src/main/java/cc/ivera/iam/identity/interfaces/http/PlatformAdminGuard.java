package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Objects;

/**
 * Three-factor Fail-Closed platform super admin guard (SPEC 48 §16.4.1):
 * Factor 1: verified gateway delegation context belongs to configured {@code rootTenantId};
 * Factor 2: caller holds active {@code SUPER_ADMIN} role in {@code rootTenantId};
 * Factor 3: enforced at endpoint level via {@code @RequirePermission} on platform-only resource codes.
 */
public final class PlatformAdminGuard {

    private final UserRepository userRepository;
    private final long rootTenantId;

    public PlatformAdminGuard(UserRepository userRepository, long rootTenantId) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.rootTenantId = rootTenantId;
    }

    public PlatformActor requirePlatformAdmin(HttpServletRequest httpRequest) {
        TrustedRequestContext ctx = TrustedRequestContextResolver.current(httpRequest)
                .orElseThrow(() -> PlatformGovernanceException.platformAdminRequired(
                        "Platform governance requires a verified root-tenant delegation context"));
        if (rootTenantId <= 0 || ctx.tenantId() != rootTenantId) {
            throw PlatformGovernanceException.platformAdminRequired(
                    "Platform governance endpoints are restricted to the configured root tenant");
        }
        if (!userRepository.isPlatformAdmin(ctx.tenantId(), ctx.subjectId())) {
            throw PlatformGovernanceException.platformAdminRequired(
                    "Platform super administrator authority is required");
        }
        return new PlatformActor(ctx.tenantId(), ctx.subjectId());
    }

    public record PlatformActor(long tenantId, long userId) {
    }
}
