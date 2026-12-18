package cc.ivera.iam.audit.infrastructure.persistence.mapper;

import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuditRetentionPersistenceMapper {

    AuditRetentionPolicy selectPolicyByTenantId(@Param("tenantId") long tenantId);

    List<AuditRetentionPolicy> selectAllPolicies();

    int insertPolicy(
            @Param("tenantId") long tenantId,
            @Param("retentionDays") int retentionDays,
            @Param("updatedBy") Long updatedBy,
            @Param("updatedAt") Instant updatedAt);

    int updatePolicyByVersion(
            @Param("tenantId") long tenantId,
            @Param("retentionDays") int retentionDays,
            @Param("updatedBy") Long updatedBy,
            @Param("updatedAt") Instant updatedAt,
            @Param("version") long version);

    int deleteExpiredBatch(
            @Param("tenantId") long tenantId,
            @Param("cutoff") Instant cutoff,
            @Param("limit") int limit);
}
