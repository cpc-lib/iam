package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.security.permission.RequirePermission;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DEF-058: SOD policy mutations must stay behind the permission interceptor.
 */
class SodPolicyControllerAuthorizationTest {

    private static final Map<String, String> EXPECTED_OPERATIONS = Map.of(
            "createPolicy", "create",
            "toggleStatus", "update",
            "evaluateConflict", "evaluate");

    @Test
    void everySodPolicyMutationDeclaresPermission() {
        for (Map.Entry<String, String> expected : EXPECTED_OPERATIONS.entrySet()) {
            Method method = Arrays.stream(SodPolicyController.class.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(expected.getKey()))
                    .findFirst()
                    .orElseThrow();

            RequirePermission permission = method.getAnnotation(RequirePermission.class);
            assertThat(permission)
                    .as("%s must declare @RequirePermission", expected.getKey())
                    .isNotNull();
            assertThat(permission.resource()).isEqualTo("sod-policy");
            assertThat(permission.operation()).isEqualTo(expected.getValue());
        }
    }
}
