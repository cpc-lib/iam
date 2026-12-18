package cc.ivera.iam.security.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.Ordered;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuration for service-to-service authentication on {@code /internal/**} endpoints (DEF-019).
 */
@ConfigurationProperties("iam.security.internal-token")
public final class IamInternalTokenSecurityProperties {

    private boolean enabled;
    private String secret = "";
    private String headerName = "X-IAM-Internal-Token";
    private List<String> protectedPaths = new ArrayList<>(List.of("/internal/**"));
    private Map<String, List<String>> allowedCallers = new LinkedHashMap<>();
    private int filterOrder = Ordered.HIGHEST_PRECEDENCE + 10;

    public void validateEnabledConfiguration() {
        if (!enabled) {
            return;
        }
        if (secret == null || secret.trim().length() < 16) {
            throw new IllegalStateException(
                    "iam.security.internal-token.secret (env IAM_INTERNAL_SERVICE_TOKEN) must be at least 16 characters when enabled");
        }
        if (protectedPaths == null || protectedPaths.isEmpty()) {
            throw new IllegalStateException("iam.security.internal-token.protected-paths must not be empty");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getHeaderName() {
        return headerName;
    }

    public void setHeaderName(String headerName) {
        this.headerName = headerName;
    }

    public List<String> getProtectedPaths() {
        return List.copyOf(protectedPaths);
    }

    public void setProtectedPaths(List<String> protectedPaths) {
        this.protectedPaths = protectedPaths == null ? new ArrayList<>() : new ArrayList<>(protectedPaths);
    }

    public Map<String, List<String>> getAllowedCallers() {
        LinkedHashMap<String, List<String>> copy = new LinkedHashMap<>();
        allowedCallers.forEach((service, tenants) -> copy.put(service,
                tenants == null ? List.of() : List.copyOf(tenants)));
        return Map.copyOf(copy);
    }

    public void setAllowedCallers(Map<String, List<String>> allowedCallers) {
        this.allowedCallers = allowedCallers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(allowedCallers);
    }

    public int getFilterOrder() {
        return filterOrder;
    }

    public void setFilterOrder(int filterOrder) {
        this.filterOrder = filterOrder;
    }
}
