package cc.ivera.iam.gateway.security;

import cc.ivera.iam.common.security.access.VerifiedAccessToken;
import reactor.core.publisher.Mono;

/** Deployment port for authoritative Redis/session-version validation. */
@FunctionalInterface
public interface ReactiveSessionStateVerifier {

    Mono<SessionStateVerification> verify(VerifiedAccessToken token);
}
