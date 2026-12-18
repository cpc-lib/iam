package cc.ivera.iam.auth.infrastructure.persistence.mapper;

import cc.ivera.iam.auth.infrastructure.persistence.row.IdentityProviderRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.OidcAuthCodeRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.OidcClientRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface OidcFederationMapper {

    int insertClient(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("clientId") String clientId,
            @Param("clientName") String clientName,
            @Param("clientSecretHash") String clientSecretHash,
            @Param("redirectUrisJson") String redirectUrisJson,
            @Param("grantTypesJson") String grantTypesJson,
            @Param("scopesJson") String scopesJson,
            @Param("pkceRequired") boolean pkceRequired,
            @Param("status") String status,
            @Param("createdBy") Long createdBy,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    List<OidcClientRow> listClients(@Param("tenantId") long tenantId);

    OidcClientRow findClient(
            @Param("tenantId") long tenantId,
            @Param("clientId") String clientId);

    int disableClient(
            @Param("tenantId") long tenantId,
            @Param("clientId") String clientId,
            @Param("updatedAt") Instant updatedAt);

    int insertAuthorizationCode(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("codeHash") String codeHash,
            @Param("clientId") String clientId,
            @Param("userId") long userId,
            @Param("redirectUri") String redirectUri,
            @Param("scope") String scope,
            @Param("codeChallenge") String codeChallenge,
            @Param("codeChallengeMethod") String codeChallengeMethod,
            @Param("expiresAt") Instant expiresAt,
            @Param("createdAt") Instant createdAt);

    OidcAuthCodeRow findAuthorizationCode(
            @Param("tenantId") long tenantId,
            @Param("codeHash") String codeHash);

    int consumeAuthorizationCode(
            @Param("tenantId") long tenantId,
            @Param("codeId") long codeId,
            @Param("consumedAt") Instant consumedAt);

    List<IdentityProviderRow> listIdentityProviders(@Param("tenantId") long tenantId);

    IdentityProviderRow findIdentityProvider(
            @Param("tenantId") long tenantId,
            @Param("providerCode") String providerCode);

    int insertIdentityProvider(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("providerCode") String providerCode,
            @Param("providerType") String providerType,
            @Param("displayName") String displayName,
            @Param("issuerUrl") String issuerUrl,
            @Param("clientId") String clientId,
            @Param("clientSecretRef") String clientSecretRef,
            @Param("metadataUrl") String metadataUrl,
            @Param("enabled") boolean enabled,
            @Param("autoProvisionScim") boolean autoProvisionScim,
            @Param("createdBy") Long createdBy,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    int updateIdentityProvider(
            @Param("tenantId") long tenantId,
            @Param("providerCode") String providerCode,
            @Param("providerType") String providerType,
            @Param("displayName") String displayName,
            @Param("issuerUrl") String issuerUrl,
            @Param("clientId") String clientId,
            @Param("clientSecretRef") String clientSecretRef,
            @Param("metadataUrl") String metadataUrl,
            @Param("enabled") boolean enabled,
            @Param("autoProvisionScim") boolean autoProvisionScim,
            @Param("updatedAt") Instant updatedAt);

    int disableIdentityProvider(
            @Param("tenantId") long tenantId,
            @Param("providerCode") String providerCode,
            @Param("updatedAt") Instant updatedAt);
}
