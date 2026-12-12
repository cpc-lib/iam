package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;

import java.util.Optional;

public interface LoginIdentityDirectory {

    Optional<ResolvedLoginIdentity> findByTenantAndIdentity(
            String tenantCode,
            IdentityType identityType,
            String normalizedIdentity);
}
