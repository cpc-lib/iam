package cc.ivera.iam.audit.application.model;

/**
 * Outcome of a hash-chain verification window. {@code verifiedCount} counts the
 * consecutive healthy rows scanned before the first broken row (or the whole
 * window when consistent); {@code firstBrokenLogId} is {@code null} when the
 * window is consistent.
 */
public record AuditChainVerificationResult(
        int verifiedCount,
        Long firstBrokenLogId,
        boolean consistent) {

    public AuditChainVerificationResult {
        if (verifiedCount < 0) {
            throw new IllegalArgumentException("verifiedCount must not be negative");
        }
    }
}
