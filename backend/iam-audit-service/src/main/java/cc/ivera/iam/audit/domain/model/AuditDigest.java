package cc.ivera.iam.audit.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Tamper-evident SHA-256 hash-chain digest for audit rows (spec §14.2.7).
 *
 * <p>The canonical form joins {@code prev|tenantId|actorId|action|resourceType|
 * resourceId|occurredAt|sourceService|sourceEventId|detail|traceId} with
 * {@code |}; absent optional values contribute the empty string. The event time
 * is the row's {@code createdAt}, which every write path stamps with the event
 * occurrence time.
 */
public final class AuditDigest {

    /** Digest prefix of the first row of every tenant chain. */
    public static final String GENESIS = "0".repeat(64);

    private static final Pattern LOWERCASE_HEX_64 = Pattern.compile("^[0-9a-f]{64}$");

    private AuditDigest() {
    }

    public static String compute(String prevDigest, AuditLog log, String sourceService, Long sourceEventId) {
        Objects.requireNonNull(log, "log must not be null");
        if (prevDigest == null || !LOWERCASE_HEX_64.matcher(prevDigest).matches()) {
            throw new IllegalArgumentException("prevDigest must be 64 lowercase hex characters");
        }
        String canonical = String.join("|",
                prevDigest,
                Long.toString(log.tenantId()),
                Long.toString(log.actorId()),
                log.action(),
                log.resourceType(),
                Long.toString(log.resourceId()),
                log.createdAt().toString(),
                sourceService == null ? "" : sourceService,
                sourceEventId == null ? "" : Long.toString(sourceEventId),
                log.detail() == null ? "" : log.detail(),
                log.traceId() == null ? "" : log.traceId());
        return sha256Hex(canonical);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16));
                hex.append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 must be available on the JVM", e);
        }
    }
}
