package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoginProjectionOutboxEventCodecTest {

    private final LoginProjectionOutboxEventCodec codec =
            new LoginProjectionOutboxEventCodec(new ObjectMapper());

    @Test
    void identityPayloadRoundTripsAndUsesBase64Utf8IdentityKey() throws Exception {
        IdentityProjectionCommand command = new IdentityProjectionCommand(
                9001L,
                2001L,
                5001L,
                "acme",
                "EMAIL",
                "用户@example.com",
                "DISABLED",
                "ACTIVE",
                "DISABLED",
                true);
        String expectedIdentityKey = Base64.getEncoder().encodeToString(
                command.identityKey().getBytes(StandardCharsets.UTF_8));

        String encoded = codec.encodeIdentity(command);
        JsonNode json = new ObjectMapper().readTree(encoded);
        assertThat(json.get("scope").asText()).isEqualTo("IDENTITY");
        assertThat(json.get("identityKey").asText()).isEqualTo(expectedIdentityKey);
        assertThat(encoded).doesNotContain(command.identityKey());
        assertThat(codec.decodeIdentity(encoded)).isEqualTo(command);

        Map<String, Object> decoded = codec.decodeToMap(encoded);
        assertThat(decoded)
                .containsEntry("identityId", 9001L)
                .containsEntry("tenantId", 2001L)
                .containsEntry("userId", 5001L)
                .containsEntry("identityKey", expectedIdentityKey)
                .containsEntry("deleted", true);
    }

    @Test
    void tenantPayloadRoundTripsWithTenantScope() throws Exception {
        TenantProjectionCommand command = new TenantProjectionCommand(
                2001L, "acme", "SUSPENDED");

        String encoded = codec.encodeTenant(command);
        JsonNode json = new ObjectMapper().readTree(encoded);
        assertThat(json.get("scope").asText()).isEqualTo("TENANT");
        assertThat(json.get("tenantStatus").asText()).isEqualTo("SUSPENDED");
        assertThat(codec.decodeTenant(encoded)).isEqualTo(command);
        assertThat(codec.decodeToMap(encoded)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "scope", "TENANT",
                "tenantId", 2001L,
                "tenantCode", "acme",
                "tenantStatus", "SUSPENDED"));
    }
}
