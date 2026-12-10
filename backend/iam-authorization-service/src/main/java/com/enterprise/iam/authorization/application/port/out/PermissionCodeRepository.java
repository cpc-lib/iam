package com.enterprise.iam.authorization.application.port.out;

import java.util.Optional;

/**
 * Resolves tenant-scoped resource and operation codes (SPEC 6.3) into the
 * numeric identifiers used by the authorization fact joins.
 */
public interface PermissionCodeRepository {

    Optional<Long> findActiveResourceId(long tenantId, String resourceCode);

    Optional<Long> findActiveOperationId(long tenantId, String operationCode);
}
