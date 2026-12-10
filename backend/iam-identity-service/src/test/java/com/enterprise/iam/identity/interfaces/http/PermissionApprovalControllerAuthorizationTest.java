package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.security.permission.RequirePermission;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DEF-057: guards against regressions where approval write endpoints lose
 * their permission declaration.
 */
class PermissionApprovalControllerAuthorizationTest {

    private static final Map<String, String> EXPECTED_OPERATIONS = Map.of(
            "submitRequest", "submit",
            "resubmitRequest", "submit",
            "cancelRequest", "cancel",
            "approveRequest", "approve",
            "rejectRequest", "reject");

    @Test
    void everyApprovalWriteEndpointDeclaresPermission() {
        for (Map.Entry<String, String> expected : EXPECTED_OPERATIONS.entrySet()) {
            Method method = Arrays.stream(PermissionApprovalController.class.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(expected.getKey()))
                    .findFirst()
                    .orElseThrow();

            RequirePermission permission = method.getAnnotation(RequirePermission.class);
            assertThat(permission)
                    .as("%s must declare @RequirePermission", expected.getKey())
                    .isNotNull();
            assertThat(permission.resource()).isEqualTo("approval");
            assertThat(permission.operation()).isEqualTo(expected.getValue());
        }
    }
}
