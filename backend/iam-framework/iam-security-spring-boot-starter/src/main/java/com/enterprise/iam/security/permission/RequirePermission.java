package com.enterprise.iam.security.permission;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Business PEP guard (SPEC 1.5): the annotated handler requires the current
 * subject to hold an ALLOW decision for the given resource/operation codes.
 * Enforcement is Fail-Closed: DENY, missing delegation context or an
 * unavailable decision engine all reject the request.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    String resource();

    String operation();
}
