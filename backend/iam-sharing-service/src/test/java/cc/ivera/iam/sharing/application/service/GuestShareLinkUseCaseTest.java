package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.sharing.application.port.out.GuestShareLinkRepository;
import cc.ivera.iam.sharing.domain.model.GuestShareLink;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round 11 regression tests for DEF-177 ② (Controlled External Guest Share Links).
 */
class GuestShareLinkUseCaseTest {

    private final Instant baseTime = Instant.parse("2026-12-16T12:00:00Z");

    @Test
    void createVerifyConsumeExhaustAndRevokeGuestShareLink() {
        InMemoryGuestRepo repo = new InMemoryGuestRepo();
        AtomicLong seq = new AtomicLong(9000L);
        Clock clock = Clock.fixed(baseTime, ZoneOffset.UTC);
        ManageGuestShareLinkUseCase useCase = new ManageGuestShareLinkUseCase(
                repo, seq::incrementAndGet, clock, null);

        ManageGuestShareLinkUseCase.IssuedGuestShareLink issued = useCase.create(
                10002L,
                2001L,
                "DOCUMENT",
                88001L,
                "Q4 财报评审稿.pdf",
                "9527",
                2,
                true,
                baseTime.plusSeconds(3600));

        assertTrue(issued.shareToken().startsWith("gsl_10002_"));
        assertTrue(issued.link().requiresPasscode());
        assertTrue(issued.link().watermarkEnforced());

        // Wrong passcode must fail closed
        ManageGuestShareLinkUseCase.GuestShareAccessException wrongPass = assertThrows(
                ManageGuestShareLinkUseCase.GuestShareAccessException.class,
                () -> useCase.verifyAndConsume(issued.shareToken(), "0000"));
        assertEquals("IAM_GUEST_SHARE_PASSCODE_INVALID", wrongPass.errorCode());

        // First valid access succeeds
        ManageGuestShareLinkUseCase.VerifiedGuestAccess v1 = useCase.verifyAndConsume(issued.shareToken(), "9527");
        assertEquals(88001L, v1.resourceId());
        assertTrue(v1.watermarkEnforced());
        assertEquals(1, v1.remainingAccessCount());

        // Second valid access exhausts quota
        ManageGuestShareLinkUseCase.VerifiedGuestAccess v2 = useCase.verifyAndConsume(issued.shareToken(), "9527");
        assertEquals(0, v2.remainingAccessCount());

        // Third attempt fails closed with EXHAUSTED
        ManageGuestShareLinkUseCase.GuestShareAccessException exhausted = assertThrows(
                ManageGuestShareLinkUseCase.GuestShareAccessException.class,
                () -> useCase.verifyAndConsume(issued.shareToken(), "9527"));
        assertEquals("IAM_GUEST_SHARE_EXHAUSTED", exhausted.errorCode());

        // Create second link and revoke it
        ManageGuestShareLinkUseCase.IssuedGuestShareLink issued2 = useCase.create(
                10002L, 2001L, "FILE", 88002L, "合同.pdf", null, 5, null, baseTime.plusSeconds(3600));
        assertTrue(useCase.revoke(10002L, 2001L, issued2.link().id()));
        ManageGuestShareLinkUseCase.GuestShareAccessException revokedEx = assertThrows(
                ManageGuestShareLinkUseCase.GuestShareAccessException.class,
                () -> useCase.verifyAndConsume(issued2.shareToken(), null));
        assertEquals("IAM_GUEST_SHARE_REVOKED", revokedEx.errorCode());

        // Malformed token fails closed
        assertThrows(IllegalArgumentException.class, () -> useCase.verifyAndConsume("bad-token", null));
    }

    private static final class InMemoryGuestRepo implements GuestShareLinkRepository {
        private final Map<Long, GuestShareLink> store = new HashMap<>();

        @Override
        public void insert(GuestShareLink link) {
            store.put(link.id(), link);
        }

        @Override
        public List<GuestShareLink> listByTenant(long tenantId, int limit) {
            return store.values().stream()
                    .filter(l -> l.tenantId() == tenantId)
                    .limit(limit)
                    .toList();
        }

        @Override
        public Optional<GuestShareLink> findById(long tenantId, long linkId) {
            GuestShareLink link = store.get(linkId);
            return link != null && link.tenantId() == tenantId ? Optional.of(link) : Optional.empty();
        }

        @Override
        public Optional<GuestShareLink> findByTokenHash(long tenantId, String tokenHash) {
            return store.values().stream()
                    .filter(l -> l.tenantId() == tenantId && l.tokenHash().equals(tokenHash))
                    .findFirst();
        }

        @Override
        public boolean incrementAccessCountIfEligible(long tenantId, long linkId, Instant now) {
            GuestShareLink link = store.get(linkId);
            if (link == null || link.tenantId() != tenantId || !link.isAccessibleAt(now)) {
                return false;
            }
            int nextCount = link.accessCount() + 1;
            String nextStatus = nextCount >= link.maxAccessCount()
                    ? GuestShareLink.STATUS_EXHAUSTED
                    : link.status();
            store.put(linkId, new GuestShareLink(
                    link.id(), link.tenantId(), link.resourceType(), link.resourceId(), link.resourceName(),
                    link.createdBy(), link.tokenHash(), link.passcodeHash(), link.maxAccessCount(),
                    nextCount, link.watermarkEnforced(), nextStatus, link.expiresAt(), link.revokedAt(),
                    link.createdAt(), now));
            return true;
        }

        @Override
        public boolean revoke(long tenantId, long linkId, Instant revokedAt) {
            GuestShareLink link = store.get(linkId);
            if (link == null || link.tenantId() != tenantId || GuestShareLink.STATUS_REVOKED.equals(link.status())) {
                return false;
            }
            store.put(linkId, new GuestShareLink(
                    link.id(), link.tenantId(), link.resourceType(), link.resourceId(), link.resourceName(),
                    link.createdBy(), link.tokenHash(), link.passcodeHash(), link.maxAccessCount(),
                    link.accessCount(), link.watermarkEnforced(), GuestShareLink.STATUS_REVOKED,
                    link.expiresAt(), revokedAt, link.createdAt(), revokedAt));
            return true;
        }
    }
}
