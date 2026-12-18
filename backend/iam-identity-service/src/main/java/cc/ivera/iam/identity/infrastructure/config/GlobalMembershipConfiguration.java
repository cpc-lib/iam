package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.GlobalIdentityRepository;
import cc.ivera.iam.identity.application.service.ManageGlobalMembershipUseCase;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcGlobalIdentityRepository;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.GlobalIdentityMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class GlobalMembershipConfiguration {

    @Bean
    public GlobalIdentityRepository globalIdentityRepository(GlobalIdentityMapper mapper) {
        return new JdbcGlobalIdentityRepository(mapper);
    }

    @Bean
    public ManageGlobalMembershipUseCase manageGlobalMembershipUseCase(
            GlobalIdentityRepository globalIdentityRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageGlobalMembershipUseCase(
                globalIdentityRepository,
                positiveIdGenerator,
                identityClock,
                auditEventRecorderProvider.getIfAvailable());
    }
}
