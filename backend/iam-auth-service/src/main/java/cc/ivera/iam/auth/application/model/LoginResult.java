package cc.ivera.iam.auth.application.model;

import java.util.Optional;

public record LoginResult(
        boolean authenticated,
        String publicCode,
        IssuedLoginSession session,
        boolean passwordResetRequired) {

    public static final String SUCCESS_CODE = "OK";
    public static final String FAILURE_CODE = "IAM_AUTHENTICATION_FAILED";
    public static final String MFA_REQUIRED_CODE = "IAM_MFA_TOTP_REQUIRED";
    public static final String MFA_ENROLLMENT_REQUIRED_CODE = "IAM_MFA_ENROLLMENT_REQUIRED";

    public LoginResult(boolean authenticated, String publicCode, IssuedLoginSession session) {
        this(authenticated, publicCode, session, false);
    }

    public LoginResult {
        if (authenticated != (session != null)) {
            throw new IllegalArgumentException("authenticated and session must be consistent");
        }
        boolean validCode = authenticated
                ? SUCCESS_CODE.equals(publicCode)
                : (FAILURE_CODE.equals(publicCode)
                        || MFA_REQUIRED_CODE.equals(publicCode)
                        || MFA_ENROLLMENT_REQUIRED_CODE.equals(publicCode));
        if (!validCode) {
            throw new IllegalArgumentException("publicCode differs from the frozen public outcome");
        }
        if (!authenticated && passwordResetRequired) {
            throw new IllegalArgumentException("passwordResetRequired cannot be true when unauthenticated");
        }
    }

    public static LoginResult authenticated(IssuedLoginSession session) {
        return new LoginResult(true, SUCCESS_CODE, session, false);
    }

    public static LoginResult authenticated(IssuedLoginSession session, boolean passwordResetRequired) {
        return new LoginResult(true, SUCCESS_CODE, session, passwordResetRequired);
    }

    public static LoginResult rejected() {
        return new LoginResult(false, FAILURE_CODE, null, false);
    }

    public static LoginResult mfaRequired() {
        return new LoginResult(false, MFA_REQUIRED_CODE, null, false);
    }

    public static LoginResult mfaEnrollmentRequired() {
        return new LoginResult(false, MFA_ENROLLMENT_REQUIRED_CODE, null, false);
    }

    public Optional<IssuedLoginSession> issuedSession() {
        return Optional.ofNullable(session);
    }

    @Override
    public String toString() {
        return "LoginResult[authenticated=" + authenticated + ", publicCode="
                + publicCode + ", session=" + (session == null ? "null" : "REDACTED") + "]";
    }
}
