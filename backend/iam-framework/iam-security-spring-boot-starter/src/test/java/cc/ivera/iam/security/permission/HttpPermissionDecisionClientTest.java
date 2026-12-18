package cc.ivera.iam.security.permission;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpPermissionDecisionClientTest {

    private static final String SECRET = "prod-internal-service-secret-2026";

    @Test
    void sendsDecisionTenantScopedTokenInsteadOfMasterSecret() throws Exception {
        AtomicReference<String> presentedToken = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/authorization/check-by-code", exchange -> {
            presentedToken.set(exchange.getRequestHeaders().getFirst("X-IAM-Internal-Token"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"success\":true,\"data\":{\"decision\":\"ALLOW\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        PermissionDecisionClient.Decision decision;
        try {
            HttpPermissionDecisionClient client = new HttpPermissionDecisionClient(
                    "http://127.0.0.1:" + server.getAddress().getPort()
                            + "/internal/v1/authorization/check-by-code",
                    "X-IAM-Internal-Token",
                    SECRET,
                    "iam-file-service",
                    Duration.ofSeconds(2));
            decision = client.decide(new PermissionCheckCommand(
                    20001L, 30001L, 40001L, "file", "read", null, "request-1", Map.of()));
        } finally {
            server.stop(0);
        }

        assertThat(decision).isEqualTo(PermissionDecisionClient.Decision.ALLOW);
        assertThat(requestBody.get()).contains("\"tenantId\":20001");
        assertThat(presentedToken.get()).isNotEqualTo(SECRET);
        assertThat(new InternalServiceTokenCodec(SECRET).verify(presentedToken.get()))
                .contains(new InternalServiceTokenCodec.ScopedToken("iam-file-service", 20001L));
    }
}
