package com.enterprise.iam.workflow;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeApprovalEngineAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that setting iam.workflow.engine=native cleanly wires NativeApprovalEngineAdapter
 * as the active FlowableEnginePort implementation.
 */
@SpringBootTest(
        classes = WorkflowApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.main.web-application-type=none",
                "management.endpoints.access.default=none",
                "iam.workflow.enabled=true",
                "iam.workflow.engine=native",
                "spring.flyway.enabled=false",
                "flowable.async-executor-activate=false",
                "spring.datasource.url=jdbc:h2:mem:wf_native_ctx;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password="
        })
class NativeWorkflowContextTest {

    @Autowired
    private FlowableEnginePort enginePort;

    @Test
    void activatesNativeEngineAdapterWhenConfigured() {
        assertThat(enginePort).isInstanceOf(NativeApprovalEngineAdapter.class);
    }
}
