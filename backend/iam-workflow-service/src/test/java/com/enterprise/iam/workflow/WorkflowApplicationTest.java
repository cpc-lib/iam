package com.enterprise.iam.workflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
        classes = WorkflowApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.main.web-application-type=none",
                "management.endpoints.access.default=none",
                "iam.workflow.enabled=false",
                "spring.flyway.enabled=false",
                "flowable.async-executor-activate=false",
                "spring.datasource.url=jdbc:h2:mem:wf_smoke;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password="
        })
class WorkflowApplicationTest {

    @Test
    void contextLoads() {
    }
}
