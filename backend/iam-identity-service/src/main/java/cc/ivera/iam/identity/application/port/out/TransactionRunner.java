package cc.ivera.iam.identity.application.port.out;

import java.util.function.Supplier;

/**
 * Outbound port for demarcating short local database transactions inside Saga-style use cases
 * without holding database locks across remote HTTP calls (DEF-170 ③).
 */
@FunctionalInterface
public interface TransactionRunner {

    TransactionRunner DIRECT = Supplier::get;

    <T> T execute(Supplier<T> action);

    default void executeWithoutResult(Runnable action) {
        execute(() -> {
            action.run();
            return null;
        });
    }
}
