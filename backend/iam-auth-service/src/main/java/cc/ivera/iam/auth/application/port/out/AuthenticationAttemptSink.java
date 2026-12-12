package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.application.model.AuthenticationAttempt;

public interface AuthenticationAttemptSink {

    void record(AuthenticationAttempt attempt);
}
