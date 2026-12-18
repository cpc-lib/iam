package cc.ivera.iam.audit.domain.model;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditDigestTest {

    private static final Instant CREATED_AT = Instant.parse("2026-10-04T12:30:00Z");

    @Test
    void genesisIsSixtyFourLowercaseZeroes() {
        assertThat(AuditDigest.GENESIS).isEqualTo("0".repeat(64));
    }

    @Test
    void computesDeterministicLowercaseHexDigest() {
        AuditLog log = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{\"requestId\":\"req-1\"}", "trace-1", CREATED_AT);

        String first = AuditDigest.compute(AuditDigest.GENESIS, log, "iam-auth-service", 9001L);
        String second = AuditDigest.compute(AuditDigest.GENESIS, log, "iam-auth-service", 9001L);

        assertThat(first).isEqualTo(second);
        assertThat(first).matches("[0-9a-f]{64}");
    }

    @Test
    void canonicalFormJoinsAllFieldsWithPipeAndEmptyStringsForNulls() {
        AuditLog log = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                null, null, CREATED_AT);
        String canonical = String.join("|",
                AuditDigest.GENESIS,
                "7", "11", "LOGIN_SUCCESS", "SESSION", "101",
                CREATED_AT.toString(),
                "", "", "", "");

        assertThat(AuditDigest.compute(AuditDigest.GENESIS, log, null, null))
                .isEqualTo(sha256Hex(canonical));
    }

    @Test
    void canonicalFormIncludesSourceAndDetailAndTraceValues() {
        AuditLog log = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{\"requestId\":\"req-1\"}", "trace-1", CREATED_AT);
        String canonical = String.join("|",
                AuditDigest.GENESIS,
                "7", "11", "LOGIN_SUCCESS", "SESSION", "101",
                CREATED_AT.toString(),
                "iam-auth-service", "9001", "{\"requestId\":\"req-1\"}", "trace-1");

        assertThat(AuditDigest.compute(AuditDigest.GENESIS, log, "iam-auth-service", 9001L))
                .isEqualTo(sha256Hex(canonical));
    }

    @Test
    void digestChangesWhenPrevDigestOrContentChanges() {
        AuditLog log = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{}", null, CREATED_AT);
        AuditLog otherDetail = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{\"other\":true}", null, CREATED_AT);
        String otherPrev = "ab".repeat(32);

        String baseline = AuditDigest.compute(AuditDigest.GENESIS, log, null, null);
        assertThat(AuditDigest.compute(otherPrev, log, null, null)).isNotEqualTo(baseline);
        assertThat(AuditDigest.compute(AuditDigest.GENESIS, otherDetail, null, null))
                .isNotEqualTo(baseline);
    }

    @Test
    void rejectsPrevDigestThatIsNotSixtyFourLowercaseHexCharacters() {
        AuditLog log = new AuditLog(
                501L, 7L, 11L, "LOGIN_SUCCESS", "SESSION", 101L,
                "{}", null, CREATED_AT);

        assertThatThrownBy(() -> AuditDigest.compute(null, log, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditDigest.compute("abc", log, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditDigest.compute("0".repeat(63), log, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditDigest.compute("A".repeat(64), log, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditDigest.compute("g".repeat(64), log, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNullLog() {
        assertThatThrownBy(() -> AuditDigest.compute(AuditDigest.GENESIS, null, null, null))
                .isInstanceOf(NullPointerException.class);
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
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
