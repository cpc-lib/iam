package com.enterprise.iam.organization.application.service;

import com.enterprise.iam.organization.application.port.out.OrganizationRepository;
import com.enterprise.iam.organization.domain.model.Organization;
import com.enterprise.iam.organization.domain.model.OrganizationLeaderChainItem;
import com.enterprise.iam.organization.domain.model.OrganizationStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GetOrganizationLeaderChainUseCaseTest {

    @Test
    void returnsLeaderChainOrderedFromDepartmentUpToRoot() {
        OrganizationRepository repository = mock(OrganizationRepository.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        Organization root = new Organization(
                100L, 1L, "hq", "HQ", null, 5001L, "/100/", 0, OrganizationStatus.ACTIVE, 0, now, now);
        Organization division = new Organization(
                200L, 1L, "rd", "R&D Center", 100L, 5002L, "/100/200/", 1, OrganizationStatus.ACTIVE, 0, now, now);
        Organization teamDept = new Organization(
                300L, 1L, "pay", "Payment Team", 200L, 5003L, "/100/200/300/", 2, OrganizationStatus.ACTIVE, 0, now, now);

        when(repository.findById(1L, 300L)).thenReturn(Optional.of(teamDept));
        when(repository.findByIds(1L, List.of(100L, 200L, 300L))).thenReturn(List.of(root, division, teamDept));

        GetOrganizationLeaderChainUseCase useCase = new GetOrganizationLeaderChainUseCase(repository);
        List<OrganizationLeaderChainItem> chain = useCase.getLeaderChain(1L, 300L, 5);

        assertThat(chain).hasSize(3);
        assertThat(chain.get(0).level()).isEqualTo(1);
        assertThat(chain.get(0).departmentId()).isEqualTo(300L);
        assertThat(chain.get(0).leaderUserId()).isEqualTo(5003L);
        assertThat(chain.get(1).level()).isEqualTo(2);
        assertThat(chain.get(1).departmentId()).isEqualTo(200L);
        assertThat(chain.get(1).leaderUserId()).isEqualTo(5002L);
        assertThat(chain.get(2).level()).isEqualTo(3);
        assertThat(chain.get(2).departmentId()).isEqualTo(100L);
        assertThat(chain.get(2).leaderUserId()).isEqualTo(5001L);
    }

    @Test
    void returnsEmptyListWhenDepartmentNotFoundOrDisabled() {
        OrganizationRepository repository = mock(OrganizationRepository.class);
        when(repository.findById(1L, 999L)).thenReturn(Optional.empty());

        GetOrganizationLeaderChainUseCase useCase = new GetOrganizationLeaderChainUseCase(repository);
        assertThat(useCase.getLeaderChain(1L, 999L, 3)).isEmpty();
    }
}
