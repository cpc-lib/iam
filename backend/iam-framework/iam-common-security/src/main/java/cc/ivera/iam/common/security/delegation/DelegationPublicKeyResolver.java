package cc.ivera.iam.common.security.delegation;

import cc.ivera.iam.common.security.jwt.Es256PublicKeyResolver;

@FunctionalInterface
public interface DelegationPublicKeyResolver extends Es256PublicKeyResolver {
}
