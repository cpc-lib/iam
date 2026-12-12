package cc.ivera.iam.gateway.security;

import cc.ivera.iam.common.security.session.SessionSecurityProjection;
import reactor.core.publisher.Mono;

/** Deployment adapter port backed by an authoritative Redis session projection. */
@FunctionalInterface
public interface ReactiveSessionSnapshotReader {

    Mono<SessionSecurityProjection> find(
            long tenantId,
            long subjectId,
            long sessionId);
}
