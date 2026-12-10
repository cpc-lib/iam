package com.enterprise.iam.workflow.interfaces.http;

import com.enterprise.iam.security.permission.RequirePermission;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the workflow model/route admin surface, including the two read-only
 * POST endpoints (BPMN validation and route preview).
 */
class WorkflowModelAdminControllerAuthorizationTest {

    private static final Map<String, String> EXPECTED_OPERATIONS = Map.ofEntries(
            Map.entry("validateBpmn", "validate"),
            Map.entry("previewRoute", "preview-route"),
            Map.entry("createModel", "create"),
            Map.entry("updateModel", "update"),
            Map.entry("publishModel", "publish"),
            Map.entry("disableModel", "disable"),
            Map.entry("createRoute", "create-route"),
            Map.entry("updateRoute", "update-route"),
            Map.entry("deleteRoute", "delete-route"));

    @Test
    void everyAdminEndpointDeclaresPermission() {
        for (Map.Entry<String, String> expected : EXPECTED_OPERATIONS.entrySet()) {
            Method method = Arrays.stream(WorkflowModelAdminController.class.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(expected.getKey()))
                    .findFirst()
                    .orElseThrow();

            RequirePermission permission = method.getAnnotation(RequirePermission.class);
            assertThat(permission)
                    .as("%s must declare @RequirePermission", expected.getKey())
                    .isNotNull();
            assertThat(permission.resource()).isEqualTo("workflow-model");
            assertThat(permission.operation()).isEqualTo(expected.getValue());
        }
    }
}
