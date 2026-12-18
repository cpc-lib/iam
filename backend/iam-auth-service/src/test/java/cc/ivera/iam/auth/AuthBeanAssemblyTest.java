package cc.ivera.iam.auth;

import cc.ivera.iam.auth.application.port.out.LoginAuditOutboxAppender;
import cc.ivera.iam.auth.application.port.out.LoginSessionIssuer;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.service.AuthenticateLoginUseCase;
import cc.ivera.iam.auth.application.service.SessionQueryUseCase;
import cc.ivera.iam.auth.infrastructure.config.AuthHttpConfiguration;
import cc.ivera.iam.auth.infrastructure.properties.SessionIssuanceProperties;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;
import cc.ivera.iam.auth.interfaces.http.AdminSessionController;
import cc.ivera.iam.auth.interfaces.http.InternalAuthSessionController;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link AuthHttpConfiguration} bean wiring with {@code iam.auth.http.enabled=true} (DEF-013).
 */
class AuthBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AuthHttpConfiguration.class,
                    AdminSessionController.class,
                    InternalAuthSessionController.class)
            .withBean(AuthPersistenceMapper.class, () -> Mockito.mock(AuthPersistenceMapper.class))
            .withBean(PlatformTransactionManager.class, () -> Mockito.mock(PlatformTransactionManager.class))
            .withBean(LoginSessionIssuer.class, () -> Mockito.mock(LoginSessionIssuer.class))
            .withBean(HmacSha256RefreshTokenHasher.class, () -> Mockito.mock(HmacSha256RefreshTokenHasher.class))
            .withBean(SessionProjectionOutboxAppender.class, () -> Mockito.mock(SessionProjectionOutboxAppender.class))
            .withBean(LoginAuditOutboxAppender.class, () -> Mockito.mock(LoginAuditOutboxAppender.class))
            .withBean(SessionIssuanceProperties.class, SessionIssuanceProperties::new)
            .withPropertyValues("iam.auth.http.enabled=true");

    @Test
    void wiresAllAuthHttpUseCasesAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(AuthenticateLoginUseCase.class);
            assertThat(ctx).hasSingleBean(SessionQueryUseCase.class);
            assertThat(ctx).hasSingleBean(AdminSessionController.class);
            assertThat(ctx).hasSingleBean(InternalAuthSessionController.class);
        });
    }
}
