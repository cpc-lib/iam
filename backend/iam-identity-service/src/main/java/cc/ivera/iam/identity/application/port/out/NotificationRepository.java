package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository {

    void insertMessage(NotificationMessage message);

    List<NotificationMessage> listMessagesByCursor(
            long tenantId,
            long recipientUserId,
            boolean unreadOnly,
            Long cursorId,
            int limit);

    long countUnread(long tenantId, long recipientUserId);

    boolean markRead(long tenantId, long recipientUserId, long notificationId, Instant readAt);

    int markAllRead(long tenantId, long recipientUserId, Instant readAt);

    List<NotificationChannelConfig> listChannels(long tenantId);

    Optional<NotificationChannelConfig> findChannel(long tenantId, String channelType);

    void upsertChannel(NotificationChannelConfig config);
}
