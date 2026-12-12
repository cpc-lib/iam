package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.application.model.IssuedLoginSession;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;

public interface LoginSessionIssuer {

    IssuedLoginSession issue(ResolvedLoginIdentity identity, String requestId);
}
