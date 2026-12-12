package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.DeadLetterReplayPublisher;
import cc.ivera.iam.audit.application.port.out.DeadLetterRepository;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterNotReplayableException;
import cc.ivera.iam.audit.domain.model.DeadLetterStateException;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReplayDeadLetterUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");

    private DeadLetterRepository repository;
    private DeadLetterReplayPublisher publisher;
    private ReplayDeadLetterUseCase useCase;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(DeadLetterRepository.class);
        publisher = Mockito.mock(DeadLetterReplayPublisher.class);
        useCase = new ReplayDeadLetterUseCase(
                repository, publisher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void replaysThenMarksRecordReplayedWithOperatorTrace() {
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(pending(9001L, 3)));
        when(repository.resolve(any(DeadLetterMessage.class))).thenReturn(true);

        DeadLetterMessage replayed = useCase.replay(1001L, 9001L, 2001L, "fixed upstream schema");

        ArgumentCaptor<DeadLetterMessage> published = ArgumentCaptor.forClass(DeadLetterMessage.class);
        verify(publisher).publish(published.capture());
        assertThat(published.getValue().status()).isEqualTo(DeadLetterStatus.REPLAYED);
        assertThat(published.getValue().replayCount()).isEqualTo(1);

        assertThat(replayed.status()).isEqualTo(DeadLetterStatus.REPLAYED);
        assertThat(replayed.resolvedBy()).isEqualTo(2001L);
        assertThat(replayed.resolvedAt()).isEqualTo(NOW);
        assertThat(replayed.resolutionNote()).isEqualTo("fixed upstream schema");

        ArgumentCaptor<DeadLetterMessage> cas = ArgumentCaptor.forClass(DeadLetterMessage.class);
        verify(repository).resolve(cas.capture());
        assertThat(cas.getValue().version()).isEqualTo(3);
    }

    @Test
    void refusesReplayWhenOriginalRoutingMetadataIsMissing() {
        when(repository.findById(1001L, 9001L))
                .thenReturn(Optional.of(pendingWithoutRouting(9001L)));

        assertThatThrownBy(() -> useCase.replay(1001L, 9001L, 2001L, null))
                .isInstanceOf(DeadLetterNotReplayableException.class);
        verify(publisher, never()).publish(any());
    }

    @Test
    void refusesReplayOfTerminalRecord() {
        DeadLetterMessage discarded = pending(9001L, 0).discard(2001L, "poison", NOW);
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(discarded));

        assertThatThrownBy(() -> useCase.replay(1001L, 9001L, 2001L, null))
                .isInstanceOf(DeadLetterStateException.class);
        verify(publisher, never()).publish(any());
    }

    @Test
    void reportsConflictWhenCompareAndSetLosesTheRace() {
        DeadLetterMessage current = pending(9001L, 0);
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(current));
        when(repository.resolve(any(DeadLetterMessage.class))).thenReturn(false);

        assertThatThrownBy(() -> useCase.replay(1001L, 9001L, 2001L, null))
                .isInstanceOf(DeadLetterStateException.class)
                .hasMessageContaining("PENDING");
    }

    @Test
    void rejectsUnknownDeadLetter() {
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.replay(1001L, 9001L, 2001L, null))
                .isInstanceOf(DeadLetterNotFoundException.class);
    }

    static DeadLetterMessage pending(long id, int version) {
        return new DeadLetterMessage(
                id, 1001L, "iam.audit.auth-login.dlq", "msg-" + id,
                "iam.audit.auth-login", "iam.domain.events", "auth.login.succeeded",
                "auth.login.succeeded", "{\"tenantId\":1001}", "{\"iam-event-type\":\"auth.login.succeeded\"}",
                "rejected", "listener retries exhausted",
                DeadLetterStatus.PENDING, 0, null,
                NOW, NOW, null, null, version);
    }

    private static DeadLetterMessage pendingWithoutRouting(long id) {
        return new DeadLetterMessage(
                id, 1001L, "iam.audit.auth-login.dlq", "msg-" + id,
                null, null, null,
                null, "{}", null, null, null,
                DeadLetterStatus.PENDING, 0, null,
                NOW, NOW, null, null, 0);
    }
}
