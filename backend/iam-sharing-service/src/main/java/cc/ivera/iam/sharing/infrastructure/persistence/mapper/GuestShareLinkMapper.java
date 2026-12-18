package cc.ivera.iam.sharing.infrastructure.persistence.mapper;

import cc.ivera.iam.sharing.infrastructure.persistence.row.GuestShareLinkRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface GuestShareLinkMapper {

    int insert(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("resourceType") String resourceType,
            @Param("resourceId") long resourceId,
            @Param("resourceName") String resourceName,
            @Param("createdBy") long createdBy,
            @Param("tokenHash") String tokenHash,
            @Param("passcodeHash") String passcodeHash,
            @Param("maxAccessCount") int maxAccessCount,
            @Param("accessCount") int accessCount,
            @Param("watermarkEnforced") boolean watermarkEnforced,
            @Param("status") String status,
            @Param("expiresAt") Instant expiresAt,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    List<GuestShareLinkRow> listByTenant(
            @Param("tenantId") long tenantId,
            @Param("limit") int limit);

    GuestShareLinkRow findById(
            @Param("tenantId") long tenantId,
            @Param("linkId") long linkId);

    GuestShareLinkRow findByTokenHash(
            @Param("tenantId") long tenantId,
            @Param("tokenHash") String tokenHash);

    int incrementAccessCountIfEligible(
            @Param("tenantId") long tenantId,
            @Param("linkId") long linkId,
            @Param("now") Instant now);

    int revoke(
            @Param("tenantId") long tenantId,
            @Param("linkId") long linkId,
            @Param("revokedAt") Instant revokedAt);
}
