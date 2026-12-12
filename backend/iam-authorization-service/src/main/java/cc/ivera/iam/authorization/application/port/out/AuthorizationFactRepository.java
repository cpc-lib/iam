package cc.ivera.iam.authorization.application.port.out;

import cc.ivera.iam.authorization.domain.model.AuthorizationFacts;
import cc.ivera.iam.authorization.domain.model.AuthorizationRequest;

public interface AuthorizationFactRepository {

    AuthorizationFacts loadFacts(AuthorizationRequest request);
}
