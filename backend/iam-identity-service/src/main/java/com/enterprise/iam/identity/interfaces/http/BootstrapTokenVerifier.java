package com.enterprise.iam.identity.interfaces.http;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Fail-Closed guard for the first-tenant bootstrap endpoint (DEF-054).
 * The configured token must be at least 32 characters; a blank configuration
 * always rejects, so production cannot accidentally expose an open bootstrap.
 */
final class BootstrapTokenVerifier {

    private static final int MINIMUM_TOKEN_LENGTH = 32;

    private BootstrapTokenVerifier() {
    }

    static boolean matches(String configuredToken, String presentedToken) {
        if (configuredToken == null || configuredToken.trim().length() < MINIMUM_TOKEN_LENGTH) {
            return false;
        }
        if (presentedToken == null || presentedToken.isBlank()) {
            return false;
        }
        byte[] expected = configuredToken.trim().getBytes(StandardCharsets.UTF_8);
        byte[] presented = presentedToken.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, presented);
    }
}
