package cc.ivera.iam.sharing.application.port.out;

import cc.ivera.iam.sharing.domain.model.GuestShareLink;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GuestShareLinkRepository {

    void insert(GuestShareLink link);

    List<GuestShareLink> listByTenant(long tenantId, int limit);

    Optional<GuestShareLink> findById(long tenantId, long linkId);

    Optional<GuestShareLink> findByTokenHash(long tenantId, String tokenHash);

    boolean incrementAccessCountIfEligible(long tenantId, long linkId, Instant now);

    boolean revoke(long tenantId, long linkId, Instant revokedAt);
}
