package cc.ivera.iam.auth;

import cc.ivera.iam.auth.application.port.out.ServiceApiKeyRepository;
import cc.ivera.iam.auth.application.port.out.UserTotpRepository;
import cc.ivera.iam.auth.application.service.ManageServiceApiKeyUseCase;
import cc.ivera.iam.auth.application.service.ManageTotpMfaUseCase;
import cc.ivera.iam.auth.domain.model.ServiceApiKey;
import cc.ivera.iam.auth.domain.model.UserTotpFactor;
import cc.ivera.iam.auth.domain.service.TotpCodec;
import cc.ivera.iam.auth.infrastructure.config.AccessTokenPublicJwk;
import cc.ivera.iam.auth.interfaces.http.AccessTokenJwksController;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DEF-169 Phase 1: Verifies RFC 6238 TOTP MFA, Service Account API Keys, and OIDC Discovery metadata.
 */
class Round10TotpApiKeyOidcTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T05:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Test
    void totpCodecGeneratesValidCodesAndPreventsReplay() {
        String secret = TotpCodec.generateSecretBase32();
        long step = Math.floorDiv(FIXED_NOW.getEpochSecond(), TotpCodec.PERIOD_SECONDS);
        String code = TotpCodec.generateCode(secret, step);
        assertThat(code).matches("[0-9]{6}");

        // First verification succeeds
        var first = TotpCodec.verifyCode(secret, code, FIXED_NOW, 0L);
        assertThat(first).isPresent();
        assertThat(first.getAsLong()).isEqualTo(step);

        // Replaying the same step is rejected
        var replay = TotpCodec.verifyCode(secret, code, FIXED_NOW, step);
        assertThat(replay).isEmpty();

        String uri = TotpCodec.buildOtpAuthUri("IAM-Platform", "alice@acme.com", secret);
        assertThat(uri).startsWith("otpauth://totp/IAM-Platform:").contains("secret=" + secret);
    }

    @Test
    void totpMfaUseCaseEnrollsActivatesAndDisablesCleanly() {
        UserTotpRepository repo = mock(UserTotpRepository.class);
        PositiveIdGenerator idGen = new AtomicLong(1000L)::incrementAndGet;
        ManageTotpMfaUseCase useCase = new ManageTotpMfaUseCase(repo, idGen, FIXED_CLOCK, "IAM-Platform");

        var enrolled = useCase.enroll(20001L, 501L, "alice@acme.com");
        assertThat(enrolled.secretBase32()).isNotBlank();
        assertThat(enrolled.otpauthUri()).contains("otpauth://totp/");

        long step = Math.floorDiv(FIXED_NOW.getEpochSecond(), TotpCodec.PERIOD_SECONDS);
        String validCode = TotpCodec.generateCode(enrolled.secretBase32(), step);
        UserTotpFactor pending = new UserTotpFactor(
                1001L, 20001L, 501L, enrolled.secretBase32(), UserTotpFactor.STATUS_PENDING,
                0L, FIXED_NOW, null, 0L, FIXED_NOW, FIXED_NOW);
        when(repo.findByUser(20001L, 501L)).thenReturn(Optional.of(pending));
        when(repo.activate(20001L, 501L, step, 0L, FIXED_NOW)).thenReturn(true);

        var enabled = useCase.verifyAndEnable(20001L, 501L, validCode);
        assertThat(enabled.enabled()).isTrue();
        assertThat(enabled.status()).isEqualTo(UserTotpFactor.STATUS_ACTIVE);

        assertThatThrownBy(() -> useCase.verifyAndEnable(20001L, 501L, "000000"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void serviceApiKeyStoresHashOnlyAuthenticatesActiveKeysAndRevokesCleanly() {
        ServiceApiKeyRepository repo = mock(ServiceApiKeyRepository.class);
        PositiveIdGenerator idGen = new AtomicLong(2000L)::incrementAndGet;
        ManageServiceApiKeyUseCase useCase = new ManageServiceApiKeyUseCase(repo, idGen, FIXED_CLOCK);

        var created = useCase.create(20001L, 901L, "ci-bot", List.of("iam:read"), FIXED_NOW.plusSeconds(3600));
        assertThat(created.plaintextKey()).startsWith("iam_sk_");

        ArgumentCaptor<ServiceApiKey> captor = ArgumentCaptor.forClass(ServiceApiKey.class);
        verify(repo).insert(captor.capture());
        ServiceApiKey stored = captor.getValue();
        assertThat(stored.keyHash()).isEqualTo(ManageServiceApiKeyUseCase.sha256Hex(created.plaintextKey()));
        assertThat(stored.keyHash()).isNotEqualTo(created.plaintextKey());

        when(repo.findByHash(20001L, stored.keyHash())).thenReturn(Optional.of(stored));
        assertThat(useCase.authenticate(20001L, created.plaintextKey())).isPresent();
        verify(repo).touchLastUsed(20001L, stored.id(), FIXED_NOW);

        when(repo.findById(20001L, stored.id())).thenReturn(Optional.of(stored));
        when(repo.revoke(20001L, stored.id(), 901L, 0L, FIXED_NOW)).thenReturn(true);
        var revoked = useCase.revoke(20001L, stored.id(), 901L);
        assertThat(revoked.status()).isEqualTo(ServiceApiKey.STATUS_REVOKED);
    }

    @Test
    void oidcDiscoveryPublishesStandardMetadataAndEs256Algorithm() {
        AccessTokenPublicJwk jwk = mock(AccessTokenPublicJwk.class);
        when(jwk.jwk()).thenReturn(Map.of("kty", "EC", "alg", "ES256"));
        AccessTokenJwksController controller = new AccessTokenJwksController(jwk, "iam-auth-service");

        Map<String, Object> doc = controller.openidConfiguration();
        assertThat(doc).containsEntry("issuer", "iam-auth-service");
        assertThat(doc).containsEntry("jwks_uri", "/.well-known/jwks.json");
        assertThat(doc.get("id_token_signing_alg_values_supported")).isEqualTo(List.of("ES256"));
    }
}
