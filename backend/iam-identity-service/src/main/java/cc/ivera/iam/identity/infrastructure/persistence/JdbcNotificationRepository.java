package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.NotificationRepository;
import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.NotificationMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.NotificationChannelRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.NotificationMessageRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcNotificationRepository implements NotificationRepository {

    private final NotificationMapper mapper;

    public JdbcNotificationRepository(NotificationMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void insertMessage(NotificationMessage message) {
        mapper.insertMessage(
                message.id(),
                message.tenantId(),
                message.recipientUserId(),
                message.category(),
                message.severity(),
                message.title(),
                message.content(),
                message.actionUrl(),
                message.channelType(),
                message.deliveryStatus(),
                message.createdBy(),
                message.createdAt());
    }

    @Override
    public List<NotificationMessage> listMessagesByCursor(
            long tenantId,
            long recipientUserId,
            boolean unreadOnly,
            Long cursorId,
            int limit) {
        return mapper.listMessagesByCursor(tenantId, recipientUserId, unreadOnly, cursorId, limit)
                .stream()
                .map(JdbcNotificationRepository::toMessage)
                .toList();
    }

    @Override
    public long countUnread(long tenantId, long recipientUserId) {
        return mapper.countUnread(tenantId, recipientUserId);
    }

    @Override
    public boolean markRead(long tenantId, long recipientUserId, long notificationId, Instant readAt) {
        return mapper.markRead(tenantId, recipientUserId, notificationId, readAt) > 0;
    }

    @Override
    public int markAllRead(long tenantId, long recipientUserId, Instant readAt) {
        return mapper.markAllRead(tenantId, recipientUserId, readAt);
    }

    @Override
    public List<NotificationChannelConfig> listChannels(long tenantId) {
        return mapper.listChannels(tenantId).stream()
                .map(JdbcNotificationRepository::toChannel)
                .toList();
    }

    @Override
    public Optional<NotificationChannelConfig> findChannel(long tenantId, String channelType) {
        return Optional.ofNullable(mapper.findChannel(tenantId, channelType))
                .map(JdbcNotificationRepository::toChannel);
    }

    @Override
    public void upsertChannel(NotificationChannelConfig config) {
        int updated = mapper.updateChannel(
                config.tenantId(),
                config.channelType(),
                config.channelName(),
                config.endpointUrl(),
                config.enabled(),
                config.quietHoursStart(),
                config.quietHoursEnd(),
                config.updatedBy(),
                config.updatedAt());
        if (updated == 0) {
            mapper.insertChannel(
                    config.id(),
                    config.tenantId(),
                    config.channelType(),
                    config.channelName(),
                    config.endpointUrl(),
                    config.enabled(),
                    config.quietHoursStart(),
                    config.quietHoursEnd(),
                    config.updatedBy(),
                    config.createdAt(),
                    config.updatedAt());
        }
    }

    private static NotificationMessage toMessage(NotificationMessageRow row) {
        return new NotificationMessage(
                row.id(),
                row.tenantId(),
                row.recipientUserId(),
                row.category(),
                row.severity(),
                row.title(),
                row.content(),
                row.actionUrl(),
                row.channelType(),
                row.deliveryStatus(),
                row.readAt(),
                row.createdBy(),
                row.createdAt());
    }

    private static NotificationChannelConfig toChannel(NotificationChannelRow row) {
        return new NotificationChannelConfig(
                row.id(),
                row.tenantId(),
                row.channelType(),
                row.channelName(),
                row.endpointUrl(),
                row.enabled(),
                row.quietHoursStart(),
                row.quietHoursEnd(),
                row.updatedBy(),
                row.createdAt(),
                row.updatedAt());
    }
}
