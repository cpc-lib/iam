package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SPEC 48 Phase 2: verifies cross-service revoked API permission pruning & plan cache invalidation.
 */
class SyncTenantEntitlementPermissionsUseCaseTest {

    @Test
    void prunesRevokedPermissionCodesAndEvictsPlanCacheOnlyWhenRowsAffected() {
        TenantPermissionBootstrapRepository repo = mock(TenantPermissionBootstrapRepository.class);
        AuthorizationPlanCache cache = mock(AuthorizationPlanCache.class);
        SyncTenantEntitlementPermissionsUseCase useCase = new SyncTenantEntitlementPermissionsUseCase(repo, cache);

        when(repo.pruneRevokedPermissionCodes(20001L, List.of("audit:read", "audit:verify"), "downgrade"))
                .thenReturn(4);
        int pruned = useCase.pruneRevokedPermissions(20001L, List.of("audit:read", "audit:verify"), "downgrade");
        assertThat(pruned).isEqualTo(4);
        verify(cache).evictTenant(20001L);

        when(repo.pruneRevokedPermissionCodes(20002L, List.of("share:create"), "noop"))
                .thenReturn(0);
        int zero = useCase.pruneRevokedPermissions(20002L, List.of("share:create"), "noop");
        assertThat(zero).isEqualTo(0);
        verify(cache, never()).evictTenant(20002L);
    }
}
