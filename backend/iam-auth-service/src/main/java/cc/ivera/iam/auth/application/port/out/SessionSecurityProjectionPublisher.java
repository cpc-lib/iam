package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.common.security.session.SessionSecurityProjection;

@FunctionalInterface
public interface SessionSecurityProjectionPublisher {

    ProjectionWriteResult publish(SessionSecurityProjection projection);
}
