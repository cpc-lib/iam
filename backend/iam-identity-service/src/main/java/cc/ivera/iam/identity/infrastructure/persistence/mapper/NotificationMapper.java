package cc.ivera.iam.identity.infrastructure.persistence.mapper;

import cc.ivera.iam.identity.infrastructure.persistence.row.NotificationChannelRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.NotificationMessageRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface NotificationMapper {

    int insertMessage(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("recipientUserId") long recipientUserId,
            @Param("category") String category,
            @Param("severity") String severity,
            @Param("title") String title,
            @Param("content") String content,
            @Param("actionUrl") String actionUrl,
            @Param("channelType") String channelType,
            @Param("deliveryStatus") String deliveryStatus,
            @Param("createdBy") Long createdBy,
            @Param("createdAt") Instant createdAt);

    List<NotificationMessageRow> listMessagesByCursor(
            @Param("tenantId") long tenantId,
            @Param("recipientUserId") long recipientUserId,
            @Param("unreadOnly") boolean unreadOnly,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit);

    long countUnread(
            @Param("tenantId") long tenantId,
            @Param("recipientUserId") long recipientUserId);

    int markRead(
            @Param("tenantId") long tenantId,
            @Param("recipientUserId") long recipientUserId,
            @Param("notificationId") long notificationId,
            @Param("readAt") Instant readAt);

    int markAllRead(
            @Param("tenantId") long tenantId,
            @Param("recipientUserId") long recipientUserId,
            @Param("readAt") Instant readAt);

    List<NotificationChannelRow> listChannels(@Param("tenantId") long tenantId);

    NotificationChannelRow findChannel(
            @Param("tenantId") long tenantId,
            @Param("channelType") String channelType);

    int insertChannel(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("channelType") String channelType,
            @Param("channelName") String channelName,
            @Param("endpointUrl") String endpointUrl,
            @Param("enabled") boolean enabled,
            @Param("quietHoursStart") String quietHoursStart,
            @Param("quietHoursEnd") String quietHoursEnd,
            @Param("updatedBy") Long updatedBy,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt);

    int updateChannel(
            @Param("tenantId") long tenantId,
            @Param("channelType") String channelType,
            @Param("channelName") String channelName,
            @Param("endpointUrl") String endpointUrl,
            @Param("enabled") boolean enabled,
            @Param("quietHoursStart") String quietHoursStart,
            @Param("quietHoursEnd") String quietHoursEnd,
            @Param("updatedBy") Long updatedBy,
            @Param("updatedAt") Instant updatedAt);
}
