package com.enterprise.iam.workflow.infrastructure.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Excludes Flowable auto-configurations whenever {@code iam.workflow.engine=native} so the
 * self-developed native approval engine starts cleanly without initializing Flowable's
 * ProcessEngine or 40+ {@code ACT_*} tables (DEF-008).
 */
public final class NativeEngineFlowableExclusionPostProcessor implements EnvironmentPostProcessor {

    private static final String[] FLOWABLE_AUTO_CONFIGS = {
            "org.flowable.spring.boot.ProcessEngineAutoConfiguration",
            "org.flowable.spring.boot.ProcessEngineServicesAutoConfiguration",
            "org.flowable.spring.boot.EndpointAutoConfiguration",
            "org.flowable.spring.boot.FlowableJpaAutoConfiguration",
            "org.flowable.spring.boot.FlowableTransactionAutoConfiguration",
            "org.flowable.spring.boot.RestApiAutoConfiguration",
            "org.flowable.spring.boot.actuate.info.FlowableInfoAutoConfiguration",
            "org.flowable.spring.boot.app.AppEngineAutoConfiguration",
            "org.flowable.spring.boot.app.AppEngineServicesAutoConfiguration",
            "org.flowable.spring.boot.idm.IdmEngineAutoConfiguration",
            "org.flowable.spring.boot.idm.IdmEngineServicesAutoConfiguration",
            "org.flowable.spring.boot.eventregistry.EventRegistryAutoConfiguration",
            "org.flowable.spring.boot.eventregistry.EventRegistryServicesAutoConfiguration"
    };

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String engine = environment.getProperty("iam.workflow.engine", "flowable");
        if (!"native".equalsIgnoreCase(engine.trim())) {
            return;
        }
        String existing = environment.getProperty("spring.autoconfigure.exclude", "");
        Set<String> excludes = new LinkedHashSet<>();
        if (!existing.isBlank()) {
            for (String item : existing.split(",")) {
                if (!item.isBlank()) {
                    excludes.add(item.trim());
                }
            }
        }
        for (String fc : FLOWABLE_AUTO_CONFIGS) {
            excludes.add(fc);
        }
        environment.getPropertySources().addFirst(
                new MapPropertySource(
                        "iamNativeWorkflowFlowableExclusion",
                        Map.of("spring.autoconfigure.exclude", String.join(",", excludes))));
    }
}
