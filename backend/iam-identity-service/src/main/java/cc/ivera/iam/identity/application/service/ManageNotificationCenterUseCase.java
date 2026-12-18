package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.pagination.CursorPageCodec;
import cc.ivera.iam.common.core.pagination.CursorPageResult;
import cc.ivera.iam.identity.application.port.out.NotificationChannelDispatcher;
import cc.ivera.iam.identity.application.port.out.NotificationRepository;
import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Unified notification center use case (DEF-177 ①):
 * in-app inbox with cursor pagination + per-tenant pluggable delivery channels.
 */
public class ManageNotificationCenterUseCase {

    private final NotificationRepository repository;
    private final NotificationChannelDispatcher dispatcher;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageNotificationCenterUseCase(
            NotificationRepository repository,
            NotificationChannelDispatcher dispatcher,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.repository = Objects.requireNonNull(repository);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
    }

    public NotificationMessage sendNotification(
            long tenantId,
            long recipientUserId,
            String category,
            String severity,
            String title,
            String content,
            String actionUrl,
            String channelType,
            Long actorId) {
        String normalizedChannel = NotificationChannelConfig.normalizeChannelType(channelType);
        Instant now = clock.instant();
        long id = idGenerator.nextId();
        String deliveryStatus = "DELIVERED";

        NotificationMessage candidate = new NotificationMessage(
                id,
                tenantId,
                recipientUserId,
                category,
                severity,
                title.trim(),
                content.trim(),
                actionUrl == null || actionUrl.isBlank() ? null : actionUrl.trim(),
                normalizedChannel,
                deliveryStatus,
                null,
                actorId,
                now);

        if (!"IN_APP".equals(normalizedChannel)) {
            NotificationChannelConfig config = repository.findChannel(tenantId, normalizedChannel).orElse(null);
            if (config == null || !config.enabled() || isInQuietHours(config.quietHoursStart(), config.quietHoursEnd(), now)) {
                deliveryStatus = "SKIPPED";
            } else {
                try {
                    NotificationChannelDispatcher.DeliveryResult outcome = dispatcher.dispatch(candidate, config);
                    deliveryStatus = outcome == null || outcome.status() == null ? "FAILED" : outcome.status();
                } catch (RuntimeException ex) {
                    deliveryStatus = "FAILED";
                }
            }
        }

        NotificationMessage persisted = new NotificationMessage(
                candidate.id(),
                candidate.tenantId(),
                candidate.recipientUserId(),
                candidate.category(),
                candidate.severity(),
                candidate.title(),
                candidate.content(),
                candidate.actionUrl(),
                candidate.channelType(),
                deliveryStatus,
                null,
                candidate.createdBy(),
                candidate.createdAt());
        repository.insertMessage(persisted);
        recordAudit(tenantId, actorId, "NOTIFICATION_SEND", "NOTIFICATION", persisted.id(),
                "recipientUserId=" + recipientUserId + ",channel=" + normalizedChannel + ",status=" + deliveryStatus);
        return persisted;
    }

    public CursorPageResult<NotificationMessage> listUserInbox(
            long tenantId,
            long userId,
            boolean unreadOnly,
            String cursor,
            Integer limit) {
        int normalizedLimit = CursorPageCodec.normalizeLimit(limit);
        Long cursorId = CursorPageCodec.decodeIdCursor(cursor);
        List<NotificationMessage> fetched = repository.listMessagesByCursor(
                tenantId, userId, unreadOnly, cursorId, normalizedLimit + 1);
        return CursorPageResult.fromPlusOne(fetched, normalizedLimit, NotificationMessage::id);
    }

    public long countUnread(long tenantId, long userId) {
        return repository.countUnread(tenantId, userId);
    }

    public boolean markRead(long tenantId, long userId, long notificationId) {
        if (notificationId <= 0) {
            throw new IllegalArgumentException("notificationId must be positive");
        }
        return repository.markRead(tenantId, userId, notificationId, clock.instant());
    }

    public int markAllRead(long tenantId, long userId) {
        return repository.markAllRead(tenantId, userId, clock.instant());
    }

    public List<NotificationChannelConfig> listChannels(long tenantId) {
        return repository.listChannels(tenantId);
    }

    /** DEF-193: Evaluates HH:mm UTC quiet-hours window (supports overnight ranges like 22:00-08:00). */
    static boolean isInQuietHours(String startHhMm, String endHhMm, Instant now) {
        if (startHhMm == null || startHhMm.isBlank() || endHhMm == null || endHhMm.isBlank()) {
            return false;
        }
        try {
            java.time.LocalTime start = java.time.LocalTime.parse(startHhMm.trim());
            java.time.LocalTime end = java.time.LocalTime.parse(endHhMm.trim());
            java.time.LocalTime current = now.atZone(java.time.ZoneOffset.UTC).toLocalTime();
            if (start.equals(end)) {
                return false;
            }
            if (start.isBefore(end)) {
                return !current.isBefore(start) && current.isBefore(end);
            }
            return !current.isBefore(start) || current.isBefore(end);
        } catch (Exception ex) {
            return false;
        }
    }

    public NotificationChannelConfig upsertChannel(
            long tenantId,
            String channelType,
            String channelName,
            String endpointUrl,
            boolean enabled,
            String quietHoursStart,
            String quietHoursEnd,
            Long actorId) {
        String normalizedType = NotificationChannelConfig.normalizeChannelType(channelType);
        Instant now = clock.instant();
        NotificationChannelConfig existing = repository.findChannel(tenantId, normalizedType).orElse(null);
        NotificationChannelConfig updated = new NotificationChannelConfig(
                existing != null ? existing.id() : idGenerator.nextId(),
                tenantId,
                normalizedType,
                channelName == null || channelName.isBlank() ? normalizedType : channelName.trim(),
                endpointUrl,
                enabled,
                quietHoursStart == null || quietHoursStart.isBlank() ? null : quietHoursStart.trim(),
                quietHoursEnd == null || quietHoursEnd.isBlank() ? null : quietHoursEnd.trim(),
                actorId,
                existing != null ? existing.createdAt() : now,
                now);
        repository.upsertChannel(updated);
        recordAudit(tenantId, actorId, "NOTIFICATION_CHANNEL_UPSERT", "NOTIFICATION_CHANNEL", updated.id(),
                "channelType=" + normalizedType + ",enabled=" + enabled);
        return updated;
    }

    private void recordAudit(
            long tenantId,
            Long actorId,
            String action,
            String resourceType,
            long resourceId,
            String detail) {
        if (auditEventRecorder == null) {
            return;
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorId != null && actorId > 0 ? actorId : 0L,
                action,
                resourceType,
                resourceId,
                Map.of("detail", detail == null ? "" : detail),
                null,
                clock.instant()));
    }
}
