package cc.ivera.iam.identity;

import cc.ivera.iam.common.core.pagination.CursorPageCodec;
import cc.ivera.iam.common.core.pagination.CursorPageResult;
import cc.ivera.iam.identity.application.port.out.NotificationChannelDispatcher;
import cc.ivera.iam.identity.application.port.out.NotificationRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.ListUsersUseCase;
import cc.ivera.iam.identity.application.service.ManageNotificationCenterUseCase;
import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import cc.ivera.iam.identity.infrastructure.notification.LoggingNotificationChannelDispatcher;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Round 11 regression tests for DEF-177 ① (Unified Notification Center) and DEF-182 ② (Keyset Cursor Pagination).
 */
class Round11NotificationAndCursorTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void notificationCenterInboxCursorReadAndChannelDispatch() {
        InMemoryNotificationRepo repo = new InMemoryNotificationRepo();
        AtomicLong seq = new AtomicLong(5000L);
        NotificationChannelDispatcher dispatcher = new LoggingNotificationChannelDispatcher();
        ManageNotificationCenterUseCase useCase = new ManageNotificationCenterUseCase(
                repo, dispatcher, seq::incrementAndGet, fixedClock, null);

        NotificationMessage m1 = useCase.sendNotification(
                10002L, 2001L, "SECURITY", "CRITICAL", "异常登录告警", "检测到新设备登录", "/profile", "IN_APP", 1001L);
        NotificationMessage m2 = useCase.sendNotification(
                10002L, 2001L, "APPROVAL", "INFO", "新审批待办", "请审批角色申请", "/identity/approvals", "IN_APP", 1001L);
        NotificationMessage m3 = useCase.sendNotification(
                10002L, 2001L, "SYSTEM", "WARNING", "外部渠道未配置", "验证诚实 SKIPPED 语义", null, "WEBHOOK", 1001L);

        assertEquals("DELIVERED", m1.deliveryStatus());
        assertEquals("DELIVERED", m2.deliveryStatus());
        assertEquals("SKIPPED", m3.deliveryStatus());
        assertEquals(3L, useCase.countUnread(10002L, 2001L));

        CursorPageResult<NotificationMessage> page1 = useCase.listUserInbox(10002L, 2001L, false, null, 2);
        assertEquals(2, page1.items().size());
        assertTrue(page1.hasMore());
        assertNotNull(page1.nextCursor());
        assertEquals(m3.id(), page1.items().get(0).id());
        assertEquals(m2.id(), page1.items().get(1).id());

        CursorPageResult<NotificationMessage> page2 =
                useCase.listUserInbox(10002L, 2001L, false, page1.nextCursor(), 2);
        assertEquals(1, page2.items().size());
        assertFalse(page2.hasMore());
        assertNull(page2.nextCursor());
        assertEquals(m1.id(), page2.items().get(0).id());

        assertTrue(useCase.markRead(10002L, 2001L, m3.id()));
        assertEquals(2L, useCase.countUnread(10002L, 2001L));
        assertEquals(2, useCase.markAllRead(10002L, 2001L));
        assertEquals(0L, useCase.countUnread(10002L, 2001L));

        NotificationChannelConfig webhook = useCase.upsertChannel(
                10002L, "WEBHOOK", "安全告警 Webhook", "https://hooks.example.com/iam", true, "23:00", "07:00", 1001L);
        assertTrue(webhook.enabled());
        NotificationMessage m4 = useCase.sendNotification(
                10002L, 2001L, "SECURITY", "CRITICAL", "Webhook 已启用", "验证已配置渠道投递", null, "WEBHOOK", 1001L);
        // DEF-193: Logging fallback dispatcher must honestly report SKIPPED for external channels (never fake DELIVERED).
        assertEquals("SKIPPED", m4.deliveryStatus());

        assertThrows(IllegalArgumentException.class, () ->
                useCase.upsertChannel(10002L, "WEBHOOK", "Bad", "ftp://invalid", true, null, null, 1001L));
    }

    @Test
    void listUsersByCursorSlicesAndDecodesNextCursor() {
        UserRepository userRepo = mock(UserRepository.class);
        Instant now = fixedClock.instant();
        User u3 = new User(303L, 10002L, "c", "C", null, null, null, null, UserStatus.ACTIVE, 1L, now, now);
        User u2 = new User(302L, 10002L, "b", "B", null, null, null, null, UserStatus.ACTIVE, 1L, now, now);
        User u1 = new User(301L, 10002L, "a", "A", null, null, null, null, UserStatus.ACTIVE, 1L, now, now);
        when(userRepo.listUsersByCursor(eq(10002L), any(), any(), any(), any(), eq(null), eq(3)))
                .thenReturn(List.of(u3, u2, u1));
        when(userRepo.listUsersByCursor(eq(10002L), any(), any(), any(), any(), eq(302L), anyInt()))
                .thenReturn(List.of(u1));

        ListUsersUseCase useCase = new ListUsersUseCase(userRepo);
        CursorPageResult<User> p1 = useCase.listUsersByCursor(10002L, null, null, null, null, null, 2);
        assertTrue(p1.hasMore());
        assertEquals(2, p1.items().size());
        assertEquals(302L, CursorPageCodec.decodeIdCursor(p1.nextCursor()));

        CursorPageResult<User> p2 = useCase.listUsersByCursor(10002L, null, null, null, null, p1.nextCursor(), 2);
        assertFalse(p2.hasMore());
        assertEquals(1, p2.items().size());
        assertEquals(301L, p2.items().get(0).id());
    }

    private static final class InMemoryNotificationRepo implements NotificationRepository {
        private final List<NotificationMessage> messages = new ArrayList<>();
        private final Map<String, NotificationChannelConfig> channels = new HashMap<>();

        @Override
        public void insertMessage(NotificationMessage message) {
            messages.add(message);
        }

        @Override
        public List<NotificationMessage> listMessagesByCursor(
                long tenantId, long recipientUserId, boolean unreadOnly, Long cursorId, int limit) {
            return messages.stream()
                    .filter(m -> m.tenantId() == tenantId && m.recipientUserId() == recipientUserId)
                    .filter(m -> !unreadOnly || !m.isRead())
                    .filter(m -> cursorId == null || m.id() < cursorId)
                    .sorted(Comparator.comparingLong(NotificationMessage::id).reversed())
                    .limit(limit)
                    .toList();
        }

        @Override
        public long countUnread(long tenantId, long recipientUserId) {
            return messages.stream()
                    .filter(m -> m.tenantId() == tenantId && m.recipientUserId() == recipientUserId && !m.isRead())
                    .count();
        }

        @Override
        public boolean markRead(long tenantId, long recipientUserId, long notificationId, Instant readAt) {
            for (int i = 0; i < messages.size(); i++) {
                NotificationMessage m = messages.get(i);
                if (m.tenantId() == tenantId && m.recipientUserId() == recipientUserId
                        && m.id() == notificationId && !m.isRead()) {
                    messages.set(i, new NotificationMessage(
                            m.id(), m.tenantId(), m.recipientUserId(), m.category(), m.severity(),
                            m.title(), m.content(), m.actionUrl(), m.channelType(), m.deliveryStatus(),
                            readAt, m.createdBy(), m.createdAt()));
                    return true;
                }
            }
            return false;
        }

        @Override
        public int markAllRead(long tenantId, long recipientUserId, Instant readAt) {
            int count = 0;
            for (int i = 0; i < messages.size(); i++) {
                NotificationMessage m = messages.get(i);
                if (m.tenantId() == tenantId && m.recipientUserId() == recipientUserId && !m.isRead()) {
                    messages.set(i, new NotificationMessage(
                            m.id(), m.tenantId(), m.recipientUserId(), m.category(), m.severity(),
                            m.title(), m.content(), m.actionUrl(), m.channelType(), m.deliveryStatus(),
                            readAt, m.createdBy(), m.createdAt()));
                    count++;
                }
            }
            return count;
        }

        @Override
        public List<NotificationChannelConfig> listChannels(long tenantId) {
            return channels.values().stream().filter(c -> c.tenantId() == tenantId).toList();
        }

        @Override
        public Optional<NotificationChannelConfig> findChannel(long tenantId, String channelType) {
            return Optional.ofNullable(channels.get(tenantId + ":" + channelType));
        }

        @Override
        public void upsertChannel(NotificationChannelConfig config) {
            channels.put(config.tenantId() + ":" + config.channelType(), config);
        }
    }
}
