package cc.ivera.iam.auth.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Pure-Java RFC 7636 PKCE S256 verifier and opaque OAuth2 code/secret helper (DEF-169 Phase 2).
 * Only S256 is accepted; {@code plain} is rejected Fail-Closed.
 */
public final class PkceVerifier {

    public static final String METHOD_S256 = "S256";
    private static final String AUTH_CODE_PREFIX = "ac_";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PkceVerifier() {
    }

    public static String computeS256Challenge(String codeVerifier) {
        if (codeVerifier == null || codeVerifier.length() < 43 || codeVerifier.length() > 128) {
            throw new IllegalArgumentException("code_verifier must be 43..128 characters per RFC 7636");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static boolean verifyS256(String codeVerifier, String expectedChallenge) {
        if (codeVerifier == null || expectedChallenge == null || expectedChallenge.isBlank()) {
            return false;
        }
        if (codeVerifier.length() < 43 || codeVerifier.length() > 128) {
            return false;
        }
        String computed = computeS256Challenge(codeVerifier);
        return MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.US_ASCII),
                expectedChallenge.getBytes(StandardCharsets.US_ASCII));
    }

    public static String generateAuthorizationCode(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return AUTH_CODE_PREFIX + tenantId + "_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static long parseTenantIdFromCode(String code) {
        if (code == null || !code.startsWith(AUTH_CODE_PREFIX)) {
            throw new IllegalArgumentException("invalid authorization code");
        }
        int sep = code.indexOf('_', AUTH_CODE_PREFIX.length());
        if (sep <= AUTH_CODE_PREFIX.length() || sep >= code.length() - 8) {
            throw new IllegalArgumentException("invalid authorization code");
        }
        try {
            long tenantId = Long.parseLong(code.substring(AUTH_CODE_PREFIX.length(), sep));
            if (tenantId <= 0) {
                throw new IllegalArgumentException("invalid authorization code");
            }
            return tenantId;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid authorization code", ex);
        }
    }

    public static String generateClientSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return "cs_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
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

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
