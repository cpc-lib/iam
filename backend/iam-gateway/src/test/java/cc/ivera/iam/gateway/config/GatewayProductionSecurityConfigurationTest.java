package cc.ivera.iam.gateway.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayProductionSecurityConfigurationTest {

    private final GatewayProductionSecurityConfiguration configuration =
            new GatewayProductionSecurityConfiguration();

    @Test
    void rejectsDisabledAccessAuthenticationOrDelegation() {
        assertThatThrownBy(() -> configuration.gatewayProductionSecurityGuard(false, true).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("access-authentication.enabled");
        assertThatThrownBy(() -> configuration.gatewayProductionSecurityGuard(true, false).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("delegation.enabled");
    }

    @Test
    void acceptsEnabledProductionSecurity() {
        assertThatCode(() -> configuration.gatewayProductionSecurityGuard(true, true).afterPropertiesSet())
                .doesNotThrowAnyException();
    }
}
