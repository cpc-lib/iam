package cc.ivera.iam.sharing;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.sharing.application.service.CreateShareUseCase;
import cc.ivera.iam.sharing.application.service.RevokeShareUseCase;
import cc.ivera.iam.sharing.infrastructure.config.SharingConfiguration;
import cc.ivera.iam.sharing.interfaces.rest.InternalShareController;
import cc.ivera.iam.sharing.interfaces.rest.ShareController;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link SharingConfiguration} bean wiring with {@code iam.sharing.enabled=true} (DEF-013).
 */
class SharingBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SharingConfiguration.class, ControllerScanConfiguration.class)
            .withBean(SqlSessionFactory.class, () -> {
                MybatisConfiguration cfg = new MybatisConfiguration();
                cfg.setEnvironment(new Environment("test", new JdbcTransactionFactory(), Mockito.mock(DataSource.class)));
                return new DefaultSqlSessionFactory(cfg);
            })
            .withBean(AuditEventRecorder.class, () -> Mockito.mock(AuditEventRecorder.class))
            .withPropertyValues("iam.sharing.enabled=true");

    @Test
    void wiresAllSharingUseCasesAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(CreateShareUseCase.class);
            assertThat(ctx).hasSingleBean(RevokeShareUseCase.class);
            assertThat(ctx).hasSingleBean(ShareController.class);
            assertThat(ctx).hasSingleBean(InternalShareController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "cc.ivera.iam.sharing.interfaces.rest")
    static class ControllerScanConfiguration {
    }
}
