package cc.ivera.iam.audit.infrastructure.persistence.mapper;

import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.infrastructure.persistence.row.DeadLetterRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DeadLetterPersistenceMapper {

    int insertDeadLetter(@Param("message") DeadLetterMessage message);

    DeadLetterRow selectByIdForTenant(@Param("tenantId") long tenantId, @Param("id") long id);

    List<DeadLetterRow> selectByCriteria(
            @Param("tenantId") long tenantId,
            @Param("status") String status,
            @Param("queueName") String queueName,
            @Param("limit") int limit);

    int resolvePending(
            @Param("id") long id,
            @Param("expectedVersion") int expectedVersion,
            @Param("status") String status,
            @Param("replayCount") int replayCount,
            @Param("resolvedBy") long resolvedBy,
            @Param("resolutionNote") String resolutionNote,
            @Param("resolvedAt") Instant resolvedAt);

    int deleteResolvedBefore(@Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
