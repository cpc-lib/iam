package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.LoginIdentityRow;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcLoginIdentityDirectoryTest {

    private final AuthPersistenceMapper mapper = mock(AuthPersistenceMapper.class);
    private final JdbcLoginIdentityDirectory directory = new JdbcLoginIdentityDirectory(mapper);

    @Test
    void readsActiveIdentityFromLocalProjection() {
        when(mapper.findLoginIdentityFromProjection("acme", "EMAIL", "alice@example.com"))
                .thenReturn(new LoginIdentityRow(1001L, 2002L, "ACTIVE"));

        Optional<ResolvedLoginIdentity> result = directory.findByTenantAndIdentity(
                "acme", IdentityType.EMAIL, "alice@example.com");

        assertThat(result).contains(new ResolvedLoginIdentity(1001L, 2002L, true));
        verify(mapper).findLoginIdentityFromProjection("acme", "EMAIL", "alice@example.com");
    }

    @Test
    void preservesInactiveUserStatus() {
        when(mapper.findLoginIdentityFromProjection("acme", "USERNAME", "alice"))
                .thenReturn(new LoginIdentityRow(1001L, 2002L, "DISABLED"));

        Optional<ResolvedLoginIdentity> result = directory.findByTenantAndIdentity(
                "acme", IdentityType.USERNAME, "alice");

        assertThat(result).contains(new ResolvedLoginIdentity(1001L, 2002L, false));
    }

    @Test
    void returnsEmptyWhenProjectionHasNoUsableIdentity() {
        when(mapper.findLoginIdentityFromProjection("acme", "PHONE", "13800000000"))
                .thenReturn(null);

        assertThat(directory.findByTenantAndIdentity("acme", IdentityType.PHONE, "13800000000"))
                .isEmpty();
    }
}
