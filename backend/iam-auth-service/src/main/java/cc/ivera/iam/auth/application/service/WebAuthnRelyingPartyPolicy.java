package cc.ivera.iam.auth.application.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * WebAuthn 依赖方（Relying Party）策略：维护 rpId 白名单解析与一次性挑战随机数生成。
 */
public final class WebAuthnRelyingPartyPolicy {

    static final String DEFAULT_RP_ID = "localhost";
    static final Set<String> DEFAULT_ALLOWED_RP_IDS = Set.of(DEFAULT_RP_ID, "iam.example.com");

    private static final int CHALLENGE_BYTES = 32;

    private final SecureRandom secureRandom;
    private final Set<String> allowedRpIds;

    public WebAuthnRelyingPartyPolicy(SecureRandom secureRandom, Set<String> allowedRpIds) {
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom must not be null");
        Set<String> normalized = allowedRpIds == null
                ? Set.of()
                : allowedRpIds.stream()
                        .filter(Objects::nonNull)
                        .map(s -> s.trim().toLowerCase(Locale.ROOT))
                        .filter(s -> !s.isBlank())
                        .collect(Collectors.toUnmodifiableSet());
        this.allowedRpIds = normalized.isEmpty() ? DEFAULT_ALLOWED_RP_IDS : normalized;
    }

    /**
     * 解析并校验 rpId，未命中白名单时 Fail-Closed 抛出 {@link SecurityException}。
     */
    public String resolveAllowedRpId(String rpId) {
        String candidate = (rpId == null || rpId.isBlank())
                ? DEFAULT_RP_ID
                : rpId.trim().toLowerCase(Locale.ROOT);
        if (!allowedRpIds.contains(candidate)) {
            throw new SecurityException("IAM_WEBAUTHN_RPID_NOT_ALLOWED: rpId is not in server allowlist");
        }
        return candidate;
    }

    public String generateChallengeBase64Url() {
        byte[] bytes = new byte[CHALLENGE_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
