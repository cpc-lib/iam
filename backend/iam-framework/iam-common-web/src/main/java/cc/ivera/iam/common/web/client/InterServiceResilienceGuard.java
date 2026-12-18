package cc.ivera.iam.common.web.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * DEF-170 ② / DEF-187: Lightweight Fail-Closed Circuit Breaker + Concurrency Bulkhead for inter-service HTTP calls.
 * Protects callers and authorization PDP links against cascading failures, HTTP 5xx storms, and HALF_OPEN thundering herds.
 */
public final class InterServiceResilienceGuard {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final String targetName;
    private final int failureThreshold;
    private final Duration openDuration;
    private final Semaphore bulkhead;
    private final Clock clock;
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicReference<Instant> openedAt = new AtomicReference<>(null);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);

    public InterServiceResilienceGuard(String targetName) {
        this(targetName, 5, Duration.ofSeconds(15), 64, Clock.systemUTC());
    }

    public InterServiceResilienceGuard(
            String targetName,
            int failureThreshold,
            Duration openDuration,
            int maxConcurrentCalls,
            Clock clock) {
        this.targetName = Objects.requireNonNull(targetName, "targetName must not be null");
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold must be >= 1");
        }
        if (maxConcurrentCalls < 1) {
            throw new IllegalArgumentException("maxConcurrentCalls must be >= 1");
        }
        this.failureThreshold = failureThreshold;
        this.openDuration = Objects.requireNonNull(openDuration, "openDuration must not be null");
        this.bulkhead = new Semaphore(maxConcurrentCalls);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public State currentState() {
        State current = state.get();
        if (current == State.OPEN) {
            Instant openTime = openedAt.get();
            if (openTime != null && !clock.instant().isBefore(openTime.plus(openDuration))) {
                return State.HALF_OPEN;
            }
        }
        return current;
    }

    public <T, E extends Throwable> T execute(CheckedSupplier<T, E> supplier) throws E {
        return execute(supplier, result -> false);
    }

    public <T, E extends Throwable> T execute(CheckedSupplier<T, E> supplier, Predicate<T> isFailureResult) throws E {
        Objects.requireNonNull(supplier, "supplier must not be null");
        Predicate<T> failurePredicate = isFailureResult == null ? result -> false : isFailureResult;
        State effective = currentState();
        if (effective == State.OPEN) {
            throw new ResilienceRejectedException(
                    "IAM_DEPENDENCY_CIRCUIT_OPEN",
                    "Circuit breaker OPEN for downstream dependency: " + targetName);
        }
        boolean acquiredHalfOpenProbe = false;
        if (effective == State.HALF_OPEN) {
            // DEF-187: Admit strictly one concurrent probe in HALF_OPEN to prevent thundering herd on recovery.
            if (!halfOpenProbeInFlight.compareAndSet(false, true)) {
                throw new ResilienceRejectedException(
                        "IAM_DEPENDENCY_CIRCUIT_OPEN",
                        "Circuit breaker HALF_OPEN probe already in flight for downstream dependency: " + targetName);
            }
            acquiredHalfOpenProbe = true;
            state.compareAndSet(State.OPEN, State.HALF_OPEN);
        }
        if (!bulkhead.tryAcquire()) {
            if (acquiredHalfOpenProbe) {
                halfOpenProbeInFlight.set(false);
            }
            throw new ResilienceRejectedException(
                    "IAM_DEPENDENCY_BULKHEAD_FULL",
                    "Concurrency bulkhead saturated for downstream dependency: " + targetName);
        }
        try {
            T result = supplier.get();
            if (failurePredicate.test(result)) {
                onFailure();
            } else {
                onSuccess();
            }
            return result;
        } catch (Throwable ex) {
            onFailure();
            throw ex;
        } finally {
            if (acquiredHalfOpenProbe) {
                halfOpenProbeInFlight.set(false);
            }
            bulkhead.release();
        }
    }

    private void onSuccess() {
        consecutiveFailures.set(0);
        openedAt.set(null);
        state.set(State.CLOSED);
    }

    private void onFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= failureThreshold || state.get() == State.HALF_OPEN) {
            openedAt.set(clock.instant());
            state.set(State.OPEN);
        }
    }

    @FunctionalInterface
    public interface CheckedSupplier<T, E extends Throwable> {
        T get() throws E;
    }

    public static final class ResilienceRejectedException extends RuntimeException {
        private final String errorCode;

        public ResilienceRejectedException(String errorCode, String message) {
            super(message);
            this.errorCode = Objects.requireNonNull(errorCode);
        }

        public String errorCode() {
            return errorCode;
        }
    }
}
