package cc.ivera.iam.idempotency.mapper;

import cc.ivera.iam.idempotency.row.RecordRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IdempotencyPersistenceMapper {

    List<RecordRow> lockRecord(@Param("tenantId") long tenantId,
                               @Param("key") String key);

    int insertClaim(@Param("tenantId") long tenantId,
                    @Param("key") String key,
                    @Param("requestHash") String requestHash,
                    @Param("status") String status,
                    @Param("expiresAt") Instant expiresAt);

    int takeOverExpiredClaim(@Param("tenantId") long tenantId,
                             @Param("key") String key,
                             @Param("requestHash") String requestHash,
                             @Param("status") String status,
                             @Param("expiresAt") Instant expiresAt);

    int commitClaim(@Param("tenantId") long tenantId,
                    @Param("key") String key,
                    @Param("committedStatus") String committedStatus,
                    @Param("responseStatus") int responseStatus,
                    @Param("responseContentType") String responseContentType,
                    @Param("responseBody") byte[] responseBody,
                    @Param("inFlightStatus") String inFlightStatus);

    int releaseClaim(@Param("tenantId") long tenantId,
                     @Param("key") String key,
                     @Param("inFlightStatus") String inFlightStatus);

    int deleteExpiredBefore(@Param("cutoff") Instant cutoff,
                            @Param("limit") int limit);
}
