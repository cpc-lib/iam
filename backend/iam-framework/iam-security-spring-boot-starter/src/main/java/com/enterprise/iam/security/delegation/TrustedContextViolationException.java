package com.enterprise.iam.security.delegation;

/**
 * Thrown when client-supplied tenant or actor parameters conflict with the cryptographically
 * verified {@link com.enterprise.iam.common.security.delegation.TrustedRequestContext}
 * established by {@link TrustedDelegationFilter} (DEF-002 IDOR/tenant spoofing defense).
 */
public final class TrustedContextViolationException extends SecurityException {

    private final String errorCode;

    public TrustedContextViolationException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
