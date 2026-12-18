package cc.ivera.iam.outbox.mapper;

import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import cc.ivera.iam.outbox.model.OutboxEvent;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface OutboxPersistenceMapper {

    int insertOutboxEvent(@Param("event") OutboxEventToAppend event);

    List<DeadOutboxRecord> selectDeadByTenant(@Param("tenantId") long tenantId,
                                              @Param("limit") int limit);

    DeadOutboxRecord selectByIdForTenant(@Param("tenantId") long tenantId,
                                         @Param("id") long id);

    int replayDead(@Param("tenantId") long tenantId,
                   @Param("id") long id,
                   @Param("now") Instant now,
                   @Param("replayCap") int replayCap);

    int grantReplayBudget(@Param("tenantId") long tenantId,
                          @Param("id") long id,
                          @Param("granted") int granted,
                          @Param("maxTotalGrantedBudget") int maxTotalGrantedBudget);

    int discardDead(@Param("tenantId") long tenantId,
                    @Param("id") long id);

    List<Long> claimableIds(@Param("now") Instant now,
                            @Param("batchSize") int batchSize);

    int claimRows(@Param("ids") List<Long> ids,
                  @Param("owner") String owner,
                  @Param("claimUntil") Instant claimUntil);

    List<OutboxEvent> loadClaimedRows(@Param("ids") List<Long> ids,
                                      @Param("owner") String owner);

    int markPublished(@Param("id") long id,
                      @Param("owner") String owner,
                      @Param("publishedAt") Instant publishedAt);

    int reschedule(@Param("id") long id,
                   @Param("owner") String owner,
                   @Param("retryCount") int retryCount,
                   @Param("nextRetryAt") Instant nextRetryAt,
                   @Param("errorCode") String errorCode);

    int markDead(@Param("id") long id,
                 @Param("owner") String owner,
                 @Param("retryCount") int retryCount,
                 @Param("errorCode") String errorCode);

    int deletePublishedBefore(@Param("cutoff") Instant cutoff,
                              @Param("limit") int limit);
}
