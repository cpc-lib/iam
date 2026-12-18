package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.LeaveRequestRepository;
import cc.ivera.iam.identity.application.service.LeaveRequestUseCase;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcLeaveRequestRepository;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.LeaveRequestMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityLeaveConfiguration {

    @Bean
    public LeaveRequestRepository leaveRequestRepository(LeaveRequestMapper mapper) {
        return new JdbcLeaveRequestRepository(mapper);
    }

    @Bean
    public LeaveRequestUseCase leaveRequestUseCase(
            LeaveRequestRepository leaveRequestRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock) {
        return new LeaveRequestUseCase(leaveRequestRepository, positiveIdGenerator, identityClock);
    }
}
