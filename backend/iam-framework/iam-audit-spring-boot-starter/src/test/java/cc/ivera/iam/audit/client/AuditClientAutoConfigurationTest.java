package cc.ivera.iam.audit.client;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.mq.IamMqAutoConfiguration;
import cc.ivera.iam.outbox.OutboxAutoConfiguration;
import cc.ivera.iam.outbox.OutboxHandlerRegistry;
import cc.ivera.iam.outbox.mapper.OutboxPersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AuditClientAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    AuditClientAutoConfiguration.class,
                    OutboxAutoConfiguration.class,
                    IamMqAutoConfiguration.class,
                    JacksonAutoConfiguration.class))
            .withBean(OutboxPersistenceMapper.class, () -> mock(OutboxPersistenceMapper.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(PositiveIdGenerator.class, () -> () -> 1001L);

    @Test
    void wiresRecorderAfterOutboxAutoConfigurationWithMultipleClockBeans() {
        contextRunner
                .withBean("serviceClock", Clock.class, Clock::systemUTC)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withPropertyValues("iam.audit.client.source-service=iam-authorization-service")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AuditEventRecorder.class);
                    assertThat(context).doesNotHaveBean(AuditEventOutboxRelayHandler.class);
                });
    }

    @Test
    void wiresRelayHandlerAndRegistersWithOutboxWhenMqEnabled() {
        contextRunner
                .withPropertyValues(
                        "iam.audit.client.source-service=iam-identity-service",
                        "iam.mq.enabled=true",
                        "iam.outbox.relay.enabled=true",
                        "iam.outbox.relay.instance-id=audit-test")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AuditEventRecorder.class);
                    assertThat(context).hasSingleBean(AuditEventOutboxRelayHandler.class);
                    assertThat(context).hasSingleBean(OutboxHandlerRegistry.class);
                });
    }

    @Test
    void failsFastWhenEnabledWithoutSourceService() {
        contextRunner
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class)
                            .hasStackTraceContaining("iam.audit.client.source-service is required");
                });
    }

    @Test
    void backsOffWhenDisabled() {
        contextRunner
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withPropertyValues("iam.audit.client.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(AuditEventRecorder.class);
                    assertThat(context).doesNotHaveBean(AuditEventOutboxRelayHandler.class);
                });
    }
}
