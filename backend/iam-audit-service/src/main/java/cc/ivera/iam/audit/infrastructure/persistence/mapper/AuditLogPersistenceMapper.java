package cc.ivera.iam.audit.infrastructure.persistence.mapper;

import cc.ivera.iam.audit.domain.model.AuditArchiveRow;
import cc.ivera.iam.audit.domain.model.AuditBucketCount;
import cc.ivera.iam.audit.domain.model.AuditLog;
import cc.ivera.iam.audit.infrastructure.persistence.row.RiskCountRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuditLogPersistenceMapper {

    int insertAuditLogChained(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("actorId") long actorId,
            @Param("action") String action,
            @Param("resourceType") String resourceType,
            @Param("resourceId") long resourceId,
            @Param("detail") String detail,
            @Param("traceId") String traceId,
            @Param("createdAt") Instant createdAt,
            @Param("prevDigest") String prevDigest,
            @Param("digest") String digest);

    int insertAuditLogChainedIfSourceEventAbsent(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("actorId") long actorId,
            @Param("action") String action,
            @Param("resourceType") String resourceType,
            @Param("resourceId") long resourceId,
            @Param("detail") String detail,
            @Param("traceId") String traceId,
            @Param("createdAt") Instant createdAt,
            @Param("sourceService") String sourceService,
            @Param("sourceEventId") long sourceEventId,
            @Param("prevDigest") String prevDigest,
            @Param("digest") String digest);

    Long selectIdBySourceEvent(
            @Param("sourceService") String sourceService,
            @Param("sourceEventId") long sourceEventId);

    List<AuditLog> selectByCriteria(
            @Param("tenantId") long tenantId,
            @Param("actorId") Long actorId,
            @Param("action") String action,
            @Param("traceId") String traceId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("limit") int limit);

    List<AuditLog> selectByCriteriaCursor(
            @Param("tenantId") long tenantId,
            @Param("actorId") Long actorId,
            @Param("action") String action,
            @Param("traceId") String traceId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit);

    long countTotalByTenant(@Param("tenantId") long tenantId);

    RiskCountRow countDenyAndHighRiskByTenant(@Param("tenantId") long tenantId);

    List<AuditBucketCount> countGroupByAction(@Param("tenantId") long tenantId);

    List<AuditBucketCount> countGroupByResourceType(@Param("tenantId") long tenantId);

    List<AuditArchiveRow> selectExportRowsByRange(
            @Param("tenantId") long tenantId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("limit") int limit,
            @Param("offset") long offset);

    List<Long> selectDistinctTenantIdsWithRowsBefore(@Param("cutoff") Instant cutoff);
}
