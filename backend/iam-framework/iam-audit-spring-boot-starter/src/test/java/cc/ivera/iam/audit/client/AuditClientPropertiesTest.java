package cc.ivera.iam.audit.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class AuditClientPropertiesTest {

    @Test
    void requiresSourceServiceWhenEnabled() {
        AuditClientProperties properties = new AuditClientProperties();
        assertThrows(IllegalStateException.class, properties::validateWhenEnabled);
        properties.setSourceService("iam-identity-service");
        assertDoesNotThrow(properties::validateWhenEnabled);
    }

    @Test
    void rejectsInvalidSourceService() {
        AuditClientProperties properties = new AuditClientProperties();
        properties.setSourceService("IAM_Identity_Service");
        assertThrows(IllegalStateException.class, properties::validateWhenEnabled);
    }

    @Test
    void skipsValidationWhenDisabled() {
        AuditClientProperties properties = new AuditClientProperties();
        properties.setEnabled(false);
        assertDoesNotThrow(properties::validateWhenEnabled);
    }

    @Test
    void rejectsBlankExchange() {
        AuditClientProperties properties = new AuditClientProperties();
        properties.setSourceService("iam-identity-service");
        properties.setExchange(" ");
        assertThrows(IllegalStateException.class, properties::validateWhenEnabled);
    }
}
