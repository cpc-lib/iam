package cc.ivera.iam.auth.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;

/**
 * WebAuthn 断言密码学校验：clientDataJSON、authenticatorData、签名与 X.509 SPKI 公钥解析。
 * 任一校验失败均以 {@link SecurityException} 抛出（DEF-084 / DEF-118 Fail-Closed）。
 */
public final class WebAuthnAssertionVerifier {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int RP_ID_HASH_LENGTH = 32;
    private static final int MIN_AUTH_DATA_LENGTH = 37;
    private static final byte FLAG_USER_PRESENT = 0x01;

    /**
     * 已校验断言结果：保留原始 authenticatorData 与签名计数器。
     */
    public record VerifiedAssertion(byte[] authenticatorData, long signCount) {
    }

    private record VerifiedAuthenticatorData(byte[] rawBytes, long signCount) {
    }

    private record ParsedPublicKey(PublicKey publicKey, String signatureAlgorithm) {
    }

    /**
     * 按 W3C 顺序校验一次认证断言：clientDataJSON → authenticatorData → 签名。
     */
    public VerifiedAssertion verifyAssertion(
            String publicKeyMaterial,
            String clientDataJsonB64,
            String signatureB64,
            String authenticatorDataB64,
            String expectedChallengeB64,
            String rpId) {
        byte[] clientDataBytes = verifyClientDataJson(clientDataJsonB64, expectedChallengeB64, rpId);
        VerifiedAuthenticatorData verifiedAuthData = verifyAuthenticatorData(authenticatorDataB64, rpId);
        byte[] signedPayload = buildSignedPayload(clientDataBytes, verifiedAuthData.rawBytes());
        byte[] signatureBytes = decodeFlexibleBase64(signatureB64, "signature");
        verifyAssertionSignature(publicKeyMaterial, signedPayload, signatureBytes);
        return new VerifiedAssertion(verifiedAuthData.rawBytes(), verifiedAuthData.signCount());
    }

    /**
     * 注册前的公钥可用性校验：无法解析即 Fail-Closed。
     */
    public void assertSupportedPublicKey(String encodedKey) {
        parsePublicKey(encodedKey);
    }

    private byte[] verifyClientDataJson(
            String clientDataJsonB64,
            String expectedChallengeB64,
            String rpId) {
        byte[] clientDataBytes = decodeFlexibleBase64(clientDataJsonB64, "clientDataJSON");
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(clientDataBytes);
        } catch (Exception ex) {
            throw new SecurityException("IAM_WEBAUTHN_CLIENT_DATA_INVALID: malformed clientDataJSON");
        }
        if (root == null || !root.isObject()) {
            throw new SecurityException("IAM_WEBAUTHN_CLIENT_DATA_INVALID: clientDataJSON must be a JSON object");
        }
        String type = root.path("type").asText("");
        if (!"webauthn.get".equals(type)) {
            throw new SecurityException("IAM_WEBAUTHN_TYPE_INVALID: expected webauthn.get");
        }
        String receivedChallenge = root.path("challenge").asText("");
        if (receivedChallenge.isBlank() || !MessageDigest.isEqual(
                receivedChallenge.getBytes(StandardCharsets.UTF_8),
                expectedChallengeB64.getBytes(StandardCharsets.UTF_8))) {
            throw new SecurityException("IAM_WEBAUTHN_CHALLENGE_MISMATCH: assertion challenge mismatch");
        }
        String origin = root.path("origin").asText("");
        if (!isOriginAllowedForRpId(origin, rpId)) {
            throw new SecurityException("IAM_WEBAUTHN_ORIGIN_INVALID: origin does not match rpId");
        }
        return clientDataBytes;
    }

    private VerifiedAuthenticatorData verifyAuthenticatorData(String authenticatorDataB64, String rpId) {
        if (authenticatorDataB64 == null || authenticatorDataB64.isBlank()) {
            throw new SecurityException("IAM_WEBAUTHN_AUTH_DATA_REQUIRED: authenticatorData is required");
        }
        byte[] authData = decodeFlexibleBase64(authenticatorDataB64.trim(), "authenticatorData");
        if (authData.length < MIN_AUTH_DATA_LENGTH) {
            throw new SecurityException("IAM_WEBAUTHN_AUTH_DATA_INVALID: authenticatorData shorter than 37 bytes");
        }
        byte[] expectedRpIdHash = sha256(rpId.getBytes(StandardCharsets.UTF_8));
        byte[] receivedRpIdHash = new byte[RP_ID_HASH_LENGTH];
        System.arraycopy(authData, 0, receivedRpIdHash, 0, RP_ID_HASH_LENGTH);
        if (!MessageDigest.isEqual(expectedRpIdHash, receivedRpIdHash)) {
            throw new SecurityException("IAM_WEBAUTHN_RPID_MISMATCH: authenticatorData rpIdHash mismatch");
        }
        // W3C WebAuthn §7.2: User Present (UP) bit (0x01) must be set.
        if ((authData[32] & FLAG_USER_PRESENT) == 0) {
            throw new SecurityException("IAM_WEBAUTHN_USER_NOT_PRESENT: UP flag not set");
        }
        long signCount = ((long) (authData[33] & 0xFF) << 24)
                | ((long) (authData[34] & 0xFF) << 16)
                | ((long) (authData[35] & 0xFF) << 8)
                | ((long) (authData[36] & 0xFF));
        return new VerifiedAuthenticatorData(authData, signCount);
    }

    private byte[] buildSignedPayload(byte[] clientDataBytes, byte[] authData) {
        byte[] clientDataHash = sha256(clientDataBytes);
        byte[] signed = new byte[authData.length + clientDataHash.length];
        System.arraycopy(authData, 0, signed, 0, authData.length);
        System.arraycopy(clientDataHash, 0, signed, authData.length, clientDataHash.length);
        return signed;
    }

    private void verifyAssertionSignature(String publicKeyMaterial, byte[] signedPayload, byte[] signatureBytes) {
        ParsedPublicKey parsed = parsePublicKey(publicKeyMaterial);
        try {
            Signature verifier = Signature.getInstance(parsed.signatureAlgorithm());
            verifier.initVerify(parsed.publicKey());
            verifier.update(signedPayload);
            if (!verifier.verify(signatureBytes)) {
                throw new SecurityException("IAM_WEBAUTHN_SIGNATURE_INVALID: assertion signature verification failed");
            }
        } catch (SecurityException ex) {
            throw ex;
        } catch (GeneralSecurityException ex) {
            throw new SecurityException("IAM_WEBAUTHN_SIGNATURE_INVALID: signature verification error", ex);
        }
    }

    private ParsedPublicKey parsePublicKey(String encodedKey) {
        byte[] keyBytes = decodeFlexibleBase64(encodedKey, "publicKey");
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        String[][] candidates = {
                {"EC", "SHA256withECDSA"},
                {"RSA", "SHA256withRSA"},
                {"Ed25519", "Ed25519"}
        };
        for (String[] candidate : candidates) {
            try {
                PublicKey key = KeyFactory.getInstance(candidate[0]).generatePublic(spec);
                return new ParsedPublicKey(key, candidate[1]);
            } catch (GeneralSecurityException ignored) {
                // Try next supported algorithm
            }
        }
        throw new SecurityException("IAM_WEBAUTHN_PUBLIC_KEY_INVALID: unsupported or malformed X.509 SPKI public key");
    }

    private static boolean isOriginAllowedForRpId(String origin, String rpId) {
        if (origin == null || origin.isBlank() || rpId == null || rpId.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(origin.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            String normalizedHost = host.toLowerCase(Locale.ROOT);
            String normalizedRpId = rpId.trim().toLowerCase(Locale.ROOT);
            boolean hostMatches = normalizedHost.equals(normalizedRpId)
                    || normalizedHost.endsWith("." + normalizedRpId);
            if (!hostMatches) {
                return false;
            }
            if ("https".equalsIgnoreCase(scheme)) {
                return true;
            }
            return "http".equalsIgnoreCase(scheme)
                    && ("localhost".equals(normalizedHost) || "127.0.0.1".equals(normalizedHost));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] decodeFlexibleBase64(String encoded, String fieldName) {
        if (encoded == null || encoded.isBlank()) {
            throw new SecurityException("IAM_WEBAUTHN_ASSERTION_INVALID: missing " + fieldName);
        }
        try {
            if (encoded.indexOf('-') >= 0 || encoded.indexOf('_') >= 0) {
                return Base64.getUrlDecoder().decode(encoded);
            }
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            try {
                return Base64.getUrlDecoder().decode(encoded);
            } catch (IllegalArgumentException ex2) {
                throw new SecurityException("IAM_WEBAUTHN_ASSERTION_INVALID: malformed base64 for " + fieldName);
            }
        }
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
