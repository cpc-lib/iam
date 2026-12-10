package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.security.permission.RequirePermission;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DEF-059: dictionary mutations must stay behind the permission interceptor.
 */
class DictControllerAuthorizationTest {

    @Test
    void dictTypeMutationsDeclarePermissions() {
        assertMutationsDeclarePermissions(
                DictTypeController.class,
                Map.of("create", "create", "update", "update", "delete", "delete"));
    }

    @Test
    void dictDataMutationsDeclarePermissions() {
        assertMutationsDeclarePermissions(
                DictDataController.class,
                Map.of("create", "create", "update", "update", "delete", "delete"));
    }

    private static void assertMutationsDeclarePermissions(
            Class<?> controller, Map<String, String> expectedOperations) {
        for (Map.Entry<String, String> expected : expectedOperations.entrySet()) {
            Method method = Arrays.stream(controller.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(expected.getKey()))
                    .findFirst()
                    .orElseThrow();

            RequirePermission permission = method.getAnnotation(RequirePermission.class);
            assertThat(permission)
                    .as("%s#%s must declare @RequirePermission", controller.getSimpleName(), expected.getKey())
                    .isNotNull();
            assertThat(permission.resource()).isEqualTo("dict");
            assertThat(permission.operation()).isEqualTo(expected.getValue());
        }
    }
}
