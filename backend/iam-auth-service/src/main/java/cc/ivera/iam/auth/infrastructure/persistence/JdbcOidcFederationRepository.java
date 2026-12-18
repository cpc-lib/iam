package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.OidcFederationRepository;
import cc.ivera.iam.auth.domain.model.IdentityProviderConfig;
import cc.ivera.iam.auth.domain.model.OidcAuthorizationCode;
import cc.ivera.iam.auth.domain.model.OidcClient;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.OidcFederationMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.IdentityProviderRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.OidcAuthCodeRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.OidcClientRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcOidcFederationRepository implements OidcFederationRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};

    private final OidcFederationMapper mapper;
    private final ObjectMapper objectMapper;

    public JdbcOidcFederationRepository(OidcFederationMapper mapper, ObjectMapper objectMapper) {
        this.mapper = Objects.requireNonNull(mapper);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public void insertClient(OidcClient client) {
        mapper.insertClient(
                client.id(),
                client.tenantId(),
                client.clientId(),
                client.clientName(),
                client.clientSecretHash(),
                writeJson(client.redirectUris()),
                writeJson(client.grantTypes()),
                writeJson(client.scopes()),
                client.pkceRequired(),
                client.status(),
                client.createdBy(),
                client.createdAt(),
                client.updatedAt());
    }

    @Override
    public List<OidcClient> listClients(long tenantId) {
        return mapper.listClients(tenantId).stream().map(this::toClient).toList();
    }

    @Override
    public Optional<OidcClient> findClient(long tenantId, String clientId) {
        return Optional.ofNullable(mapper.findClient(tenantId, clientId)).map(this::toClient);
    }

    @Override
    public boolean disableClient(long tenantId, String clientId, Instant updatedAt) {
        return mapper.disableClient(tenantId, clientId, updatedAt) > 0;
    }

    @Override
    public void insertAuthorizationCode(OidcAuthorizationCode code) {
        mapper.insertAuthorizationCode(
                code.id(),
                code.tenantId(),
                code.codeHash(),
                code.clientId(),
                code.userId(),
                code.redirectUri(),
                code.scope(),
                code.codeChallenge(),
                code.codeChallengeMethod(),
                code.expiresAt(),
                code.createdAt());
    }

    @Override
    public Optional<OidcAuthorizationCode> findAuthorizationCode(long tenantId, String codeHash) {
        return Optional.ofNullable(mapper.findAuthorizationCode(tenantId, codeHash))
                .map(JdbcOidcFederationRepository::toAuthCode);
    }

    @Override
    public boolean consumeAuthorizationCode(long tenantId, long codeId, Instant consumedAt) {
        return mapper.consumeAuthorizationCode(tenantId, codeId, consumedAt) > 0;
    }

    @Override
    public List<IdentityProviderConfig> listIdentityProviders(long tenantId) {
        return mapper.listIdentityProviders(tenantId).stream()
                .map(JdbcOidcFederationRepository::toProvider)
                .toList();
    }

    @Override
    public Optional<IdentityProviderConfig> findIdentityProvider(long tenantId, String providerCode) {
        return Optional.ofNullable(mapper.findIdentityProvider(tenantId, providerCode))
                .map(JdbcOidcFederationRepository::toProvider);
    }

    @Override
    public void upsertIdentityProvider(IdentityProviderConfig config) {
        int updated = mapper.updateIdentityProvider(
                config.tenantId(),
                config.providerCode(),
                config.providerType(),
                config.displayName(),
                config.issuerUrl(),
                config.clientId(),
                config.clientSecretRef(),
                config.metadataUrl(),
                config.enabled(),
                config.autoProvisionScim(),
                config.updatedAt());
        if (updated == 0) {
            mapper.insertIdentityProvider(
                    config.id(),
                    config.tenantId(),
                    config.providerCode(),
                    config.providerType(),
                    config.displayName(),
                    config.issuerUrl(),
                    config.clientId(),
                    config.clientSecretRef(),
                    config.metadataUrl(),
                    config.enabled(),
                    config.autoProvisionScim(),
                    config.createdBy(),
                    config.createdAt(),
                    config.updatedAt());
        }
    }

    @Override
    public boolean disableIdentityProvider(long tenantId, String providerCode, Instant updatedAt) {
        return mapper.disableIdentityProvider(tenantId, providerCode, updatedAt) > 0;
    }

    private OidcClient toClient(OidcClientRow row) {
        return new OidcClient(
                row.id(),
                row.tenantId(),
                row.clientId(),
                row.clientName(),
                row.clientSecretHash(),
                readJsonList(row.redirectUrisJson()),
                readJsonList(row.grantTypesJson()),
                readJsonList(row.scopesJson()),
                row.pkceRequired(),
                row.status(),
                row.createdBy(),
                row.createdAt(),
                row.updatedAt());
    }

    private static OidcAuthorizationCode toAuthCode(OidcAuthCodeRow row) {
        return new OidcAuthorizationCode(
                row.id(),
                row.tenantId(),
                row.codeHash(),
                row.clientId(),
                row.userId(),
                row.redirectUri(),
                row.scope(),
                row.codeChallenge(),
                row.codeChallengeMethod(),
                row.expiresAt(),
                row.consumedAt(),
                row.createdAt());
    }

    private static IdentityProviderConfig toProvider(IdentityProviderRow row) {
        return new IdentityProviderConfig(
                row.id(),
                row.tenantId(),
                row.providerCode(),
                row.providerType(),
                row.displayName(),
                row.issuerUrl(),
                row.clientId(),
                row.clientSecretRef(),
                row.metadataUrl(),
                row.enabled(),
                row.autoProvisionScim(),
                row.createdBy(),
                row.createdAt(),
                row.updatedAt());
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("failed to serialize OIDC client list field", ex);
        }
    }

    private List<String> readJsonList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(raw, STRING_LIST);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
