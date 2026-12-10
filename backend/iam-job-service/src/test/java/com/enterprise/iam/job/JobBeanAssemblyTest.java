package com.enterprise.iam.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.enterprise.iam.job.application.service.ListJobsUseCase;
import com.enterprise.iam.job.application.service.PauseJobUseCase;
import com.enterprise.iam.job.application.service.ResumeJobUseCase;
import com.enterprise.iam.job.application.service.TriggerJobUseCase;
import com.enterprise.iam.job.infrastructure.config.JobConfiguration;
import com.enterprise.iam.job.interfaces.http.JobManagementController;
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
 * Verifies full production {@link JobConfiguration} bean wiring with {@code iam.job.enabled=true} (DEF-013).
 */
class JobBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(JobConfiguration.class, ControllerScanConfiguration.class)
            .withBean(SqlSessionFactory.class, () -> {
                MybatisConfiguration cfg = new MybatisConfiguration();
                cfg.setEnvironment(new Environment("test", new JdbcTransactionFactory(), Mockito.mock(DataSource.class)));
                return new DefaultSqlSessionFactory(cfg);
            })
            .withPropertyValues("iam.job.enabled=true");

    @Test
    void wiresAllJobUseCasesExecutorsAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(ListJobsUseCase.class);
            assertThat(ctx).hasSingleBean(TriggerJobUseCase.class);
            assertThat(ctx).hasSingleBean(PauseJobUseCase.class);
            assertThat(ctx).hasSingleBean(ResumeJobUseCase.class);
            assertThat(ctx).hasSingleBean(JobManagementController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "com.enterprise.iam.job.interfaces.http")
    static class ControllerScanConfiguration {
    }
}
