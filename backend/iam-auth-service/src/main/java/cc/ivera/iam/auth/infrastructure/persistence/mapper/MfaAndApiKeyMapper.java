package cc.ivera.iam.auth.infrastructure.persistence.mapper;

import cc.ivera.iam.auth.infrastructure.persistence.row.ServiceApiKeyRow;
import cc.ivera.iam.auth.infrastructure.persistence.row.UserTotpFactorRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface MfaAndApiKeyMapper {

    UserTotpFactorRow selectTotpByUser(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId);

    int upsertPendingTotp(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("secretBase32") String secretBase32,
            @Param("now") Instant now);

    int activateTotp(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("verifiedStep") long verifiedStep,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int updateTotpVerifiedStep(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("verifiedStep") long verifiedStep,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int disableTotp(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int insertServiceApiKey(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("keyName") String keyName,
            @Param("keyPrefix") String keyPrefix,
            @Param("keyHash") String keyHash,
            @Param("scopesJson") String scopesJson,
            @Param("status") String status,
            @Param("expiresAt") Instant expiresAt,
            @Param("createdBy") long createdBy,
            @Param("now") Instant now);

    List<ServiceApiKeyRow> selectServiceApiKeysByTenant(@Param("tenantId") long tenantId);

    ServiceApiKeyRow selectServiceApiKeyById(
            @Param("tenantId") long tenantId,
            @Param("id") long id);

    ServiceApiKeyRow selectServiceApiKeyByHash(
            @Param("tenantId") long tenantId,
            @Param("keyHash") String keyHash);

    int revokeServiceApiKey(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("revokedBy") long revokedBy,
            @Param("expectedVersion") long expectedVersion,
            @Param("revokedAt") Instant revokedAt);

    int touchServiceApiKeyLastUsed(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("now") Instant now);
}
