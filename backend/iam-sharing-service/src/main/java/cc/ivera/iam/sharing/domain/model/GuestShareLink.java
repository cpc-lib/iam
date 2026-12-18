package cc.ivera.iam.sharing.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Controlled external guest share link (DEF-177 ②):
 * time-limited, access-count-limited, optional SHA-256 passcode, mandatory watermark flag.
 */
public record GuestShareLink(
        long id,
        long tenantId,
        String resourceType,
        long resourceId,
        String resourceName,
        long createdBy,
        String tokenHash,
        String passcodeHash,
        int maxAccessCount,
        int accessCount,
        boolean watermarkEnforced,
        String status,
        Instant expiresAt,
        Instant revokedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_REVOKED = "REVOKED";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_EXHAUSTED = "EXHAUSTED";
    private static final String TOKEN_PREFIX = "gsl_";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public GuestShareLink {
        if (id <= 0) {
            throw new IllegalArgumentException("guest share link id must be positive");
        }
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (resourceType == null || resourceType.isBlank()) {
            throw new IllegalArgumentException("resourceType must not be blank");
        }
        if (resourceId <= 0) {
            throw new IllegalArgumentException("resourceId must be positive");
        }
        if (maxAccessCount <= 0 || maxAccessCount > 10000) {
            throw new IllegalArgumentException("maxAccessCount must be between 1 and 10000");
        }
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt must not be null");
        }
    }

    public boolean requiresPasscode() {
        return passcodeHash != null && !passcodeHash.isBlank();
    }

    public boolean isAccessibleAt(Instant now) {
        return STATUS_ACTIVE.equals(status)
                && revokedAt == null
                && expiresAt.isAfter(now)
                && accessCount < maxAccessCount;
    }

    public static String generateToken(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        byte[] random = new byte[24];
        SECURE_RANDOM.nextBytes(random);
        return TOKEN_PREFIX + tenantId + "_" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public static long parseTenantIdFromToken(String token) {
        if (token == null || !token.startsWith(TOKEN_PREFIX)) {
            throw new IllegalArgumentException("invalid guest share token");
        }
        int sep = token.indexOf('_', TOKEN_PREFIX.length());
        if (sep <= TOKEN_PREFIX.length() || sep >= token.length() - 8) {
            throw new IllegalArgumentException("invalid guest share token");
        }
        try {
            long tenantId = Long.parseLong(token.substring(TOKEN_PREFIX.length(), sep));
            if (tenantId <= 0) {
                throw new IllegalArgumentException("invalid guest share token");
            }
            return tenantId;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid guest share token", ex);
        }
    }

    public static String sha256Hex(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static String hashPasscodeSalted(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        byte[] salt = new byte[16];
        SECURE_RANDOM.nextBytes(salt);
        String saltHex = HexFormat.of().formatHex(salt);
        return "v2:" + saltHex + ":" + sha256Hex(saltHex + ":" + raw);
    }

    public static boolean verifyPasscode(String storedHash, String suppliedRaw) {
        if (storedHash == null || storedHash.isBlank() || suppliedRaw == null || suppliedRaw.isEmpty()) {
            return false;
        }
        if (storedHash.startsWith("v2:")) {
            String[] parts = storedHash.split(":", 3);
            if (parts.length != 3 || parts[1].isEmpty() || parts[2].isEmpty()) {
                return false;
            }
            return constantTimeHashEquals(parts[2], sha256Hex(parts[1] + ":" + suppliedRaw));
        }
        return constantTimeHashEquals(storedHash, sha256Hex(suppliedRaw));
    }

    public static boolean constantTimeHashEquals(String expectedHex, String actualHex) {
        if (expectedHex == null || actualHex == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.UTF_8),
                actualHex.getBytes(StandardCharsets.UTF_8));
    }
}
