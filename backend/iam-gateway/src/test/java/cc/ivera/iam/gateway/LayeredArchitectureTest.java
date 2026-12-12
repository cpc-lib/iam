package cc.ivera.iam.gateway;

import cc.ivera.iam.testsupport.architecture.LayeredArchitectureRules;
import org.junit.jupiter.api.Test;

class LayeredArchitectureTest {

    @Test
    void respectsFrozenServiceLayers() {
        LayeredArchitectureRules.verify("cc.ivera.iam.gateway");
    }
}

