package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.infrastructure.config.AccessTokenPublicJwk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Publishes the access-token verification key as a standard JWKS document and
 * OpenID Connect Discovery metadata ({@code /.well-known/openid-configuration}, DEF-169).
 * Deliberately unauthenticated: the payload carries public key and protocol discovery
 * metadata only, so the body is raw standard JSON rather than the service's {@code ApiResponse} envelope.
 */
@RestController
@ConditionalOnProperty(
        prefix = "iam.auth.session-issuance",
        name = "enabled",
        havingValue = "true")
public class AccessTokenJwksController {

    public static final String JWKS_PATH = "/internal/v1/crypto/jwks.json";
    public static final String WELL_KNOWN_JWKS_PATH = "/.well-known/jwks.json";
    public static final String WELL_KNOWN_OIDC_CONFIG_PATH = "/.well-known/openid-configuration";

    private final AccessTokenPublicJwk accessTokenPublicJwk;
    private final String issuer;

    public AccessTokenJwksController(AccessTokenPublicJwk accessTokenPublicJwk) {
        this(accessTokenPublicJwk, "iam-auth-service");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AccessTokenJwksController(
            AccessTokenPublicJwk accessTokenPublicJwk,
            @Value("${iam.auth.session-issuance.issuer:iam-auth-service}") String issuer) {
        this.accessTokenPublicJwk = accessTokenPublicJwk;
        this.issuer = issuer;
    }

    @GetMapping(path = {JWKS_PATH, WELL_KNOWN_JWKS_PATH}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> jwks() {
        return Map.of("keys", List.of(accessTokenPublicJwk.jwk()));
    }

    @GetMapping(path = WELL_KNOWN_OIDC_CONFIG_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> openidConfiguration() {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("issuer", issuer);
        doc.put("authorization_endpoint", resolveEndpoint("/api/v1/oauth2/authorize"));
        doc.put("token_endpoint", resolveEndpoint("/api/v1/oauth2/token"));
        doc.put("jwks_uri", resolveEndpoint(WELL_KNOWN_JWKS_PATH));
        doc.put("response_types_supported", List.of("code"));
        doc.put("grant_types_supported", List.of("authorization_code", "password", "refresh_token"));
        doc.put("code_challenge_methods_supported", List.of("S256"));
        doc.put("id_token_signing_alg_values_supported", List.of("ES256"));
        doc.put("token_endpoint_auth_methods_supported", List.of("client_secret_post"));
        doc.put("scopes_supported", List.of("openid", "profile", "email", "iam:admin"));
        return doc;
    }

    private String resolveEndpoint(String path) {
        if (issuer != null && (issuer.startsWith("https://") || issuer.startsWith("http://"))) {
            String base = issuer.endsWith("/") ? issuer.substring(0, issuer.length() - 1) : issuer;
            return base + path;
        }
        return path;
    }
}
