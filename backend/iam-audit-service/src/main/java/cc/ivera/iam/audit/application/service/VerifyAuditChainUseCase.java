package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.model.AuditChainVerificationResult;
import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.domain.model.AuditChainRow;
import cc.ivera.iam.audit.domain.model.AuditDigest;
import cc.ivera.iam.audit.domain.model.AuditLog;

import java.util.List;
import java.util.Objects;

/**
 * Re-verifies the per-tenant audit hash chain over an id window (spec §14.2.7).
 *
 * <p>Every row's stored digest is recomputed from its own stored
 * {@code prev_digest}; from the second row on, {@code prev_digest} must also
 * equal the previous row's digest. The window's first row accepts its stored
 * {@code prev_digest} as the given prefix so retention purging of older rows
 * does not break verification — but a first row whose digest no longer
 * recomputes is still reported broken (Fail-Closed).
 */
public final class VerifyAuditChainUseCase {

    private static final int DEFAULT_LIMIT = 200;
    private static final int MAX_LIMIT = 2000;

    private final AuditChainPort auditChainPort;

    public VerifyAuditChainUseCase(AuditChainPort auditChainPort) {
        this.auditChainPort = Objects.requireNonNull(auditChainPort);
    }

    public AuditChainVerificationResult verify(long tenantId, long afterId, int limit) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        long cursor = Math.max(afterId, 0L);
        int effectiveLimit = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);

        List<AuditChainRow> rows = auditChainPort.chainWindow(tenantId, cursor, effectiveLimit);
        int verifiedCount = 0;
        String previousDigest = null;
        AuditChainRow lastRow = null;
        for (int index = 0; index < rows.size(); index++) {
            AuditChainRow row = rows.get(index);
            if (!isHealthy(row, index == 0, previousDigest)) {
                return new AuditChainVerificationResult(verifiedCount, row.id(), false);
            }
            verifiedCount++;
            previousDigest = row.digest();
            lastRow = row;
        }
        // DEF-198: When reaching the end of the tenant's chain, verify tail matches iam_audit_chain_anchor
        // so unauthorized tail truncation or full-table wipes are detected (Fail-Closed).
        if (rows.size() < effectiveLimit) {
            var anchorOpt = auditChainPort.findAnchor(tenantId);
            if (anchorOpt.isPresent()) {
                var anchor = anchorOpt.get();
                if (lastRow == null) {
                    if (cursor == 0L) {
                        return new AuditChainVerificationResult(0, anchor.lastLogId(), false);
                    }
                } else if (lastRow.id() != anchor.lastLogId()
                        || !Objects.equals(lastRow.digest(), anchor.lastDigest())) {
                    return new AuditChainVerificationResult(verifiedCount, lastRow.id(), false);
                }
            }
        }
        return new AuditChainVerificationResult(verifiedCount, null, true);
    }

    private static boolean isHealthy(AuditChainRow row, boolean first, String previousDigest) {
        String recomputed;
        try {
            recomputed = AuditDigest.compute(
                    row.prevDigest(),
                    new AuditLog(
                            row.id(),
                            row.tenantId(),
                            row.actorId(),
                            row.action(),
                            row.resourceType(),
                            row.resourceId(),
                            row.detail(),
                            row.traceId(),
                            row.createdAt()),
                    row.sourceService(),
                    row.sourceEventId());
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (!recomputed.equals(row.digest())) {
            return false;
        }
        return first || Objects.equals(row.prevDigest(), previousDigest);
    }
}
