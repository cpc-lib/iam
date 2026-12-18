package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.NotificationChannelDispatcher;
import cc.ivera.iam.identity.application.port.out.NotificationRepository;
import cc.ivera.iam.identity.application.service.ManageNotificationCenterUseCase;
import cc.ivera.iam.identity.infrastructure.notification.LoggingNotificationChannelDispatcher;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcNotificationRepository;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.NotificationMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class NotificationCenterConfiguration {

    @Bean
    public NotificationRepository notificationRepository(NotificationMapper mapper) {
        return new JdbcNotificationRepository(mapper);
    }

    @Bean
    @ConditionalOnMissingBean(NotificationChannelDispatcher.class)
    public NotificationChannelDispatcher notificationChannelDispatcher() {
        return new LoggingNotificationChannelDispatcher();
    }

    @Bean
    public ManageNotificationCenterUseCase manageNotificationCenterUseCase(
            NotificationRepository notificationRepository,
            NotificationChannelDispatcher notificationChannelDispatcher,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageNotificationCenterUseCase(
                notificationRepository,
                notificationChannelDispatcher,
                positiveIdGenerator,
                identityClock,
                auditEventRecorderProvider.getIfAvailable());
    }
}
