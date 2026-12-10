package com.enterprise.iam.identity.interfaces.http;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BootstrapTokenVerifierTest {

    private static final String TOKEN = "bootstrap-token-0123456789-abcdefghij";

    @Test
    void acceptsMatchingConfiguredToken() {
        assertThat(BootstrapTokenVerifier.matches(TOKEN, TOKEN)).isTrue();
    }

    @Test
    void rejectsBlankConfiguration() {
        assertThat(BootstrapTokenVerifier.matches("", TOKEN)).isFalse();
        assertThat(BootstrapTokenVerifier.matches(null, TOKEN)).isFalse();
    }

    @Test
    void rejectsShortConfiguration() {
        assertThat(BootstrapTokenVerifier.matches("too-short", "too-short")).isFalse();
    }

    @Test
    void rejectsMissingOrWrongPresentedToken() {
        assertThat(BootstrapTokenVerifier.matches(TOKEN, null)).isFalse();
        assertThat(BootstrapTokenVerifier.matches(TOKEN, " ")).isFalse();
        assertThat(BootstrapTokenVerifier.matches(TOKEN, TOKEN + "-wrong")).isFalse();
    }
}
