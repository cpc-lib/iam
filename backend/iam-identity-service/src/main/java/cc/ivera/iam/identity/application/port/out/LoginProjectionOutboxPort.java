package cc.ivera.iam.identity.application.port.out;

import java.time.Instant;

/** Appends complete login-projection snapshots inside the caller's active write transaction. */
public interface LoginProjectionOutboxPort {

    String EVENT_TYPE = "identity.login-projection.changed";
    String AGGREGATE_TYPE = "LOGIN_PROJECTION";
    int SCHEMA_VERSION = 1;

    void appendIdentityChanged(IdentityProjectionCommand command, Instant occurredAt);

    void appendTenantChanged(TenantProjectionCommand command, Instant occurredAt);
}
