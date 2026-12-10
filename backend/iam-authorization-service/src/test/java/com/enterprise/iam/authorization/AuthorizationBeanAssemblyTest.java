package com.enterprise.iam.authorization;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.enterprise.iam.authorization.application.service.AbacPolicyUseCase;
import com.enterprise.iam.authorization.application.service.AuthorizationCheckUseCase;
import com.enterprise.iam.authorization.application.service.ExplainDecisionUseCase;
import com.enterprise.iam.authorization.infrastructure.config.AuthorizationConfiguration;
import com.enterprise.iam.authorization.interfaces.http.AbacPolicyController;
import com.enterprise.iam.authorization.interfaces.http.AuthorizationCheckController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link AuthorizationConfiguration} bean wiring with {@code iam.authorization.enabled=true} (DEF-013).
 */
class AuthorizationBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AuthorizationConfiguration.class, ControllerScanConfiguration.class)
            .withBean(SqlSessionFactory.class, () -> {
                MybatisConfiguration cfg = new MybatisConfiguration();
                cfg.setEnvironment(new Environment("test", new JdbcTransactionFactory(), Mockito.mock(DataSource.class)));
                return new DefaultSqlSessionFactory(cfg);
            })
            .withBean(PlatformTransactionManager.class, () -> Mockito.mock(PlatformTransactionManager.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("iam.authorization.enabled=true");

    @Test
    void wiresAllAuthorizationUseCasesAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(AuthorizationCheckUseCase.class);
            assertThat(ctx).hasSingleBean(ExplainDecisionUseCase.class);
            assertThat(ctx).hasSingleBean(AbacPolicyUseCase.class);
            assertThat(ctx).hasSingleBean(AuthorizationCheckController.class);
            assertThat(ctx).hasSingleBean(AbacPolicyController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "com.enterprise.iam.authorization.interfaces.http")
    static class ControllerScanConfiguration {
    }
}
