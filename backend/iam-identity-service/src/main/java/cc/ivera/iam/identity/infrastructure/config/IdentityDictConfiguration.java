package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.DictDataRepository;
import cc.ivera.iam.identity.application.port.out.DictTypeRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.service.DictDataUseCase;
import cc.ivera.iam.identity.application.service.DictTypeUseCase;
import cc.ivera.iam.identity.interfaces.http.DictDataController;
import cc.ivera.iam.identity.interfaces.http.DictTypeController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Dictionary type/data use cases and REST controllers of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityDictConfiguration {

    @Bean
    public DictTypeUseCase dictTypeUseCase(
            DictTypeRepository dictTypeRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock) {
        return new DictTypeUseCase(dictTypeRepository, positiveIdGenerator, identityClock);
    }

    @Bean
    public DictDataUseCase dictDataUseCase(
            DictDataRepository dictDataRepository,
            DictTypeRepository dictTypeRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock) {
        return new DictDataUseCase(dictDataRepository, dictTypeRepository, positiveIdGenerator, identityClock);
    }

    @Bean
    public DictTypeController dictTypeController(DictTypeUseCase dictTypeUseCase) {
        return new DictTypeController(dictTypeUseCase);
    }

    @Bean
    public DictDataController dictDataController(DictDataUseCase dictDataUseCase) {
        return new DictDataController(dictDataUseCase);
    }
}
