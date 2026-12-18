package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.domain.model.UserTotpFactor;

import java.time.Instant;
import java.util.Optional;

public interface UserTotpRepository {

    Optional<UserTotpFactor> findByUser(long tenantId, long userId);

    void upsertPending(long id, long tenantId, long userId, String secretBase32, Instant now);

    boolean activate(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now);

    boolean updateVerifiedStep(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now);

    boolean disable(long tenantId, long userId, long expectedVersion, Instant now);
}
