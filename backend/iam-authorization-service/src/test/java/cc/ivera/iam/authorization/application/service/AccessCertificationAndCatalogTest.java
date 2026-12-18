package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AccessCertificationRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import cc.ivera.iam.authorization.domain.model.AccessCertificationCampaign;
import cc.ivera.iam.authorization.domain.model.AccessCertificationItem;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DEF-176 ①③: Verifies declarative permission catalog registration and access certification campaigns.
 */
class AccessCertificationAndCatalogTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T04:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Test
    void certificationCampaignSnapshotsRevokesPermissionAndEvictsPlanCache() {
        AccessCertificationRepository certRepo = mock(AccessCertificationRepository.class);
        PermissionVersionRepository versionRepo = mock(PermissionVersionRepository.class);
        AuthorizationPlanCache planCache = mock(AuthorizationPlanCache.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        PositiveIdGenerator idGen = new AtomicLong(30000L)::incrementAndGet;

        when(certRepo.snapshotActiveRolePermissionsToCampaign(eq(20001L), any(Long.class), eq(FIXED_NOW)))
                .thenReturn(15);

        AccessCertificationUseCase useCase = new AccessCertificationUseCase(
                certRepo, versionRepo, planCache, idGen, FIXED_CLOCK, auditRecorder);

        var created = useCase.createCampaign(20001L, 901L, "2026 Q4 季度权限复核", "Quarterly review", null);
        assertThat(created.itemCount()).isEqualTo(15);
        assertThat(created.campaign().status()).isEqualTo(AccessCertificationCampaign.STATUS_OPEN);

        long campId = created.campaign().id();
        when(certRepo.findCampaignById(20001L, campId)).thenReturn(Optional.of(created.campaign()));
        AccessCertificationItem item = new AccessCertificationItem(
                40001L, 20001L, campId, 501L, 601L, "audit", "archive-export",
                AccessCertificationItem.DECISION_PENDING, null, null, null, 0L, FIXED_NOW, FIXED_NOW);
        when(certRepo.findItemById(20001L, campId, 40001L)).thenReturn(Optional.of(item));
        when(certRepo.recordItemDecision(20001L, campId, 40001L, "REVOKE", 902L, "不再需要", 0L, FIXED_NOW))
                .thenReturn(true);
        when(certRepo.revokeSingleRolePermission(20001L, 501L, 601L, FIXED_NOW)).thenReturn(1);

        var decided = useCase.decideItem(20001L, campId, 40001L, 902L, "REVOKE", "不再需要");
        assertThat(decided.decision()).isEqualTo(AccessCertificationItem.DECISION_REVOKE);
        verify(certRepo).revokeSingleRolePermission(20001L, 501L, 601L, FIXED_NOW);
        verify(versionRepo).incrementTenantPermissionVersion(eq(20001L), any());
        verify(planCache).evictTenant(20001L);

        when(certRepo.closeCampaign(20001L, campId, 901L, 0L, FIXED_NOW)).thenReturn(true);
        var closed = useCase.closeCampaign(20001L, campId, 901L);
        assertThat(closed.status()).isEqualTo(AccessCertificationCampaign.STATUS_CLOSED);
    }

    @Test
    void registerPermissionCatalogDelegatesIdempotentlyWithoutAutoGranting() {
        TenantPermissionBootstrapRepository repo = mock(TenantPermissionBootstrapRepository.class);
        Map<String, List<String>> entries = Map.of("billing-invoice", List.of("read", "export"));
        when(repo.registerCatalogEntries(20001L, entries)).thenReturn(2);

        RegisterPermissionCatalogUseCase useCase = new RegisterPermissionCatalogUseCase(repo);
        assertThat(useCase.register(20001L, entries)).isEqualTo(2);
        verify(repo).registerCatalogEntries(20001L, entries);
    }
}
