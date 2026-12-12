package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.common.security.session.SessionSecurityProjection;

import java.time.Instant;

/**
 * Appends a projection event inside the caller's existing session write transaction.
 */
@FunctionalInterface
public interface SessionProjectionOutboxAppender {

    void append(long eventId, SessionSecurityProjection projection, Instant occurredAt);
}
