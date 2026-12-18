package cc.ivera.iam.common.security.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InternalServiceTokenCodecTest {

    private static final String SECRET = "prod-internal-service-secret-2026";

    private final InternalServiceTokenCodec codec = new InternalServiceTokenCodec(SECRET);

    @Test
    void verifiesTokenOnlyForItsSignedServiceAndTenant() {
        String token = codec.issue("iam-identity-service", 20001L);

        assertThat(codec.verify(token))
                .contains(new InternalServiceTokenCodec.ScopedToken("iam-identity-service", 20001L));
        assertThat(token.split(":")).hasSize(3);
        assertThat(token).doesNotContain(SECRET);

        String differentService = token.replace("iam-identity-service", "iam-workflow-service");
        String differentTenant = token.replace(":20001:", ":20002:");
        assertThat(codec.verify(differentService)).isEmpty();
        assertThat(codec.verify(differentTenant)).isEmpty();
    }

    @Test
    void rejectsMasterSecretMalformedTokensAndTokensFromAnotherSecret() {
        String token = codec.issue("iam-job-service", 0L);

        assertThat(codec.verify(SECRET)).isEmpty();
        assertThat(codec.verify("not-a-scoped-token")).isEmpty();
        assertThat(codec.verify(token + "tampered")).isEmpty();
        assertThat(new InternalServiceTokenCodec("another-internal-secret").verify(token)).isEmpty();
    }
}
