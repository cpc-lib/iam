package cc.ivera.iam.auth.domain.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.OptionalLong;

/**
 * Pure-Java RFC 6238 TOTP (HMAC-SHA1, 6 digits, 30-second time step) and RFC 4648 Base32 codec (DEF-169).
 */
public final class TotpCodec {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    public static final long PERIOD_SECONDS = 30L;
    private static final int DIGITS = 6;
    private static final int MODULUS = 1_000_000;

    private TotpCodec() {
    }

    public static String generateSecretBase32() {
        byte[] bytes = new byte[20];
        SECURE_RANDOM.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public static String buildOtpAuthUri(String issuer, String accountLabel, String secretBase32) {
        String safeIssuer = (issuer == null || issuer.isBlank()) ? "IAM-Platform" : issuer.trim();
        String safeAccount = (accountLabel == null || accountLabel.isBlank()) ? "user" : accountLabel.trim();
        String label = urlEncode(safeIssuer) + ":" + urlEncode(safeAccount);
        return "otpauth://totp/" + label
                + "?secret=" + secretBase32
                + "&issuer=" + urlEncode(safeIssuer)
                + "&algorithm=SHA1&digits=" + DIGITS
                + "&period=" + PERIOD_SECONDS;
    }

    public static String generateCode(String secretBase32, long timeStep) {
        byte[] key = decodeBase32(secretBase32);
        byte[] data = ByteBuffer.allocate(8).putLong(timeStep).array();
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % MODULUS;
            return String.format("%06d", otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 unavailable", e);
        }
    }

    /**
     * Verifies a 6-digit TOTP code against {@code currentStep - 1 .. currentStep + 1}
     * and rejects any step {@code <= lastVerifiedStep} to prevent code replay.
     */
    public static OptionalLong verifyCode(
            String secretBase32,
            String candidateCode,
            Instant now,
            long lastVerifiedStep) {
        if (candidateCode == null) {
            return OptionalLong.empty();
        }
        String normalized = candidateCode.trim();
        if (!normalized.matches("[0-9]{6}")) {
            return OptionalLong.empty();
        }
        long currentStep = Math.floorDiv(now.getEpochSecond(), PERIOD_SECONDS);
        for (long delta = -1L; delta <= 1L; delta++) {
            long step = currentStep + delta;
            if (step <= lastVerifiedStep) {
                continue;
            }
            String expected = generateCode(secretBase32, step);
            if (constantTimeEquals(expected, normalized)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    static String encodeBase32(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                bitsLeft -= 5;
                out.append(BASE32_ALPHABET.charAt(index));
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            out.append(BASE32_ALPHABET.charAt(index));
        }
        return out.toString();
    }

    static byte[] decodeBase32(String base32) {
        String clean = base32.trim().toUpperCase().replace("=", "").replace(" ", "");
        int outLen = (clean.length() * 5) / 8;
        byte[] result = new byte[outLen];
        int buffer = 0;
        int bitsLeft = 0;
        int pos = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(clean.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Invalid Base32 character in TOTP secret");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                result[pos++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return result;
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }

    private static String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
