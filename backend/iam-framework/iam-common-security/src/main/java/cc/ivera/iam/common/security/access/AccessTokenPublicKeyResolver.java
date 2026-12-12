package cc.ivera.iam.common.security.access;

import cc.ivera.iam.common.security.jwt.Es256PublicKeyResolver;

@FunctionalInterface
public interface AccessTokenPublicKeyResolver extends Es256PublicKeyResolver {
}
