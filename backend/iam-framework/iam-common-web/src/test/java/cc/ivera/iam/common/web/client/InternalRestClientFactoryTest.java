package cc.ivera.iam.common.web.client;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalRestClientFactoryTest {

    private static final String SECRET = "prod-internal-service-secret-2026";

    @AfterEach
    void resetEnvironment() {
        InternalRestClientFactory.setEnvironment(null);
    }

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
    void derivesServiceAndTenantScopedTokenFromActualRequest() throws Exception {
        AtomicReference<String> presentedToken = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/auth/sessions/revoke-user", exchange -> {
            presentedToken.set(exchange.getRequestHeaders().getFirst("X-IAM-Internal-Token"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        InternalRestClientFactory.setEnvironment(new MockEnvironment()
                .withProperty("spring.application.name", "iam-identity-service")
                .withProperty("iam.security.internal-token.secret", SECRET));
        try {
            RestClient client = InternalRestClientFactory.create(
                    "http://127.0.0.1:" + server.getAddress().getPort());
            client.post()
                    .uri("/internal/v1/auth/sessions/revoke-user")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("tenantId", "20001", "userId", "30001"))
                    .retrieve()
                    .toBodilessEntity();
        } finally {
            server.stop(0);
        }

        assertThat(receivedBody.get()).contains("\"tenantId\":\"20001\"");
        assertThat(presentedToken.get()).isNotEqualTo(SECRET);
        assertThat(new InternalServiceTokenCodec(SECRET).verify(presentedToken.get()))
                .contains(new InternalServiceTokenCodec.ScopedToken("iam-identity-service", 20001L));
    }

    @Test
    void resolvesTenantFromEverySupportedRequestShapeAndRejectsAmbiguity() {
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/identity/users/1?tenantId=20001"), new byte[0]))
                .isEqualTo(20001L);
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/auth/sessions/revoke-user"),
                "{\"tenantId\":\"20001\"}".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(20001L);
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/authorization/tenants/20001/bootstrap-permissions"),
                "{\"adminRoleId\":1}".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(20001L);
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/files/reconcile-quotas"), new byte[0]))
                .isZero();
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/auth/sessions/revoke-user?tenantId=20001"),
                "{\"tenantId\":20002}".getBytes(StandardCharsets.UTF_8)))
                .isNull();
        assertThat(InternalRestClientFactory.resolveRequestTenantId(
                URI.create("http://localhost/internal/v1/unknown"), new byte[0]))
                .isNull();
    }

    @Test
    void rejectsNullBaseUrl() {
        assertThatThrownBy(() -> InternalRestClientFactory.create(null))
                .isInstanceOf(NullPointerException.class);
    }
}
