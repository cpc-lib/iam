package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.domain.model.IdentityProviderConfig;
import cc.ivera.iam.auth.domain.model.OidcAuthorizationCode;
import cc.ivera.iam.auth.domain.model.OidcClient;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OidcFederationRepository {

    void insertClient(OidcClient client);

    List<OidcClient> listClients(long tenantId);

    Optional<OidcClient> findClient(long tenantId, String clientId);

    boolean disableClient(long tenantId, String clientId, Instant updatedAt);

    void insertAuthorizationCode(OidcAuthorizationCode code);

    Optional<OidcAuthorizationCode> findAuthorizationCode(long tenantId, String codeHash);

    boolean consumeAuthorizationCode(long tenantId, long codeId, Instant consumedAt);

    List<IdentityProviderConfig> listIdentityProviders(long tenantId);

    Optional<IdentityProviderConfig> findIdentityProvider(long tenantId, String providerCode);

    void upsertIdentityProvider(IdentityProviderConfig config);

    boolean disableIdentityProvider(long tenantId, String providerCode, Instant updatedAt);
}
