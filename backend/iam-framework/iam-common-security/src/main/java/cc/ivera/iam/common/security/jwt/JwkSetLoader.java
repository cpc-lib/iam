package cc.ivera.iam.common.security.jwt;

@FunctionalInterface
public interface JwkSetLoader {

    String load();
}
