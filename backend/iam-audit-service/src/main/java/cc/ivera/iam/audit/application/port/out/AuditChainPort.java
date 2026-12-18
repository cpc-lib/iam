package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditChainAnchor;
import cc.ivera.iam.audit.domain.model.AuditChainRow;

import java.util.List;
import java.util.Optional;

/**
 * Per-tenant hash-chain state (spec §14.2.7). Implementations must execute
 * {@link #lockAnchor(long)} with {@code SELECT ... FOR UPDATE} inside the
 * caller's transaction so a tenant's chain extends strictly serially.
 */
public interface AuditChainPort {

    Optional<AuditChainAnchor> lockAnchor(long tenantId);

    /** Read current chain anchor for tail-truncation verification (DEF-198). */
    default Optional<AuditChainAnchor> findAnchor(long tenantId) {
        return Optional.empty();
    }

    void upsertAnchor(AuditChainAnchor anchor);

    /** Rows with {@code id > afterId} ordered by {@code id} ascending. */
    List<AuditChainRow> chainWindow(long tenantId, long afterId, int limit);
}
