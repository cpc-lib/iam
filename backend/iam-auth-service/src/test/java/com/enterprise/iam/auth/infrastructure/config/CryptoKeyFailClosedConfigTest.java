package com.enterprise.iam.auth.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that default {@code application.yml} contains zero hardcoded private key PEMs
 * or HMAC secrets (DEF-003 Fail-Closed key management).
 */
class CryptoKeyFailClosedConfigTest {

    @Test
    void defaultApplicationYamlContainsNoHardcodedPrivateKeysOrSecrets() throws Exception {
        String yaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertThat(yaml).doesNotContain("BEGIN PRIVATE KEY");
        assertThat(yaml).doesNotContain("my0B0ntBsG9HvQdJx6c1Go9DDJiDu3X7fbRr3Juu44k=");
        assertThat(yaml).contains("${IAM_AUTH_CRYPTO_ACCESS_TOKEN_PRIVATE_KEY_PEM:}");
        assertThat(yaml).contains("${IAM_AUTH_CRYPTO_REFRESH_TOKEN_HMAC_SECRET:}");
    }

    @Test
    void prodProfileEnforcesDelegationAndIdempotency() throws Exception {
        String prodYaml = new ClassPathResource("application-prod.yml").getContentAsString(StandardCharsets.UTF_8);
        assertThat(prodYaml).contains("enabled: true");
        assertThat(prodYaml).contains("jwks-allow-http: ${IAM_DELEGATION_JWKS_ALLOW_HTTP:false}");
    }
}
