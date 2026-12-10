package com.enterprise.iam.common.web.client;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalRestClientFactoryTest {

    @Test
    void createsClientWithDefaultsAndCustomTimeouts() {
        RestClient defaultClient = InternalRestClientFactory.create("http://localhost:8082");
        assertThat(defaultClient).isNotNull();

        RestClient customClient = InternalRestClientFactory.create(
                "http://localhost:8089",
                Duration.ofSeconds(1),
                Duration.ofSeconds(3),
                "internal-secret");
        assertThat(customClient).isNotNull();
    }

    @Test
    void rejectsNullBaseUrl() {
        assertThatThrownBy(() -> InternalRestClientFactory.create(null))
                .isInstanceOf(NullPointerException.class);
    }
}
