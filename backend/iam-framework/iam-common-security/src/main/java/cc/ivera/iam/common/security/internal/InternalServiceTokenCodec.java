package cc.ivera.iam.common.security.internal;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/** Derives and verifies service-and-tenant-scoped internal service credentials. */
public final class InternalServiceTokenCodec {

    private static final String VERSION = "iam-internal-v1";
    private static final Pattern SERVICE_NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final byte[] secret;

    public InternalServiceTokenCodec(String secret) {
        if (secret == null || secret.trim().length() < 16) {
            throw new IllegalArgumentException("secret must be at least 16 characters");
        }
        this.secret = secret.trim().getBytes(StandardCharsets.UTF_8);
    }

    public String issue(String serviceName, long tenantId) {
        validateServiceName(serviceName);
        if (tenantId < 0) {
            throw new IllegalArgumentException("tenantId must not be negative");
        }
        String service = serviceName.trim();
        String tenant = Long.toString(tenantId);
        return service + ":" + tenant + ":" + URL_ENCODER.encodeToString(sign(service, tenant));
    }

    public Optional<ScopedToken> verify(String presentedToken) {
        if (presentedToken == null || presentedToken.isBlank()) {
            return Optional.empty();
        }
        String[] parts = presentedToken.trim().split(":", -1);
        if (parts.length != 3 || !SERVICE_NAME.matcher(parts[0]).matches()) {
            return Optional.empty();
        }
        long tenantId;
        try {
            if (!parts[1].matches("0|[1-9][0-9]{0,18}")) {
                return Optional.empty();
            }
            tenantId = Long.parseLong(parts[1]);
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
        byte[] presentedSignature;
        try {
            presentedSignature = URL_DECODER.decode(parts[2]);
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(sign(parts[0], parts[1]), presentedSignature)) {
            return Optional.empty();
        }
        return Optional.of(new ScopedToken(parts[0], tenantId));
    }

    private byte[] sign(String serviceName, String tenantId) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            mac.update(VERSION.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '\n');
            mac.update(serviceName.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '\n');
            mac.update(tenantId.getBytes(StandardCharsets.UTF_8));
            return mac.doFinal();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 is unavailable", exception);
        }
    }

    private static void validateServiceName(String serviceName) {
        if (serviceName == null || !SERVICE_NAME.matcher(serviceName.trim()).matches()) {
            throw new IllegalArgumentException("serviceName must be a lowercase service identifier");
        }
    }

    public record ScopedToken(String serviceName, long tenantId) {
    }
}
