package com.enterprise.iam.sharing;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.enterprise.iam.sharing.application.service.CreateShareUseCase;
import com.enterprise.iam.sharing.application.service.RevokeShareUseCase;
import com.enterprise.iam.sharing.infrastructure.config.SharingConfiguration;
import com.enterprise.iam.sharing.interfaces.rest.InternalShareController;
import com.enterprise.iam.sharing.interfaces.rest.ShareController;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link SharingConfiguration} bean wiring with {@code iam.sharing.enabled=true} (DEF-013).
 */
class SharingBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SharingConfiguration.class)
            .withBean(SqlSessionFactory.class, () -> {
                MybatisConfiguration cfg = new MybatisConfiguration();
                cfg.setEnvironment(new Environment("test", new JdbcTransactionFactory(), Mockito.mock(DataSource.class)));
                return new DefaultSqlSessionFactory(cfg);
            })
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
}
