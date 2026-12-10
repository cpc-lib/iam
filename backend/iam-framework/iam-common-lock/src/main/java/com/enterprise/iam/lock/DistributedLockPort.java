package com.enterprise.iam.lock;

import java.time.Duration;
import java.util.Optional;

/**
 * Distributed mutual-exclusion lock port for multi-replica scheduled workers (DEF-081).
 */
public interface DistributedLockPort {

    Optional<LockHandle> tryLock(String lockKey, Duration leaseTime);

    default boolean runWithLock(String lockKey, Duration leaseTime, Runnable task) {
        Optional<LockHandle> acquired = tryLock(lockKey, leaseTime);
        if (acquired.isEmpty()) {
            return false;
        }
        try (LockHandle handle = acquired.get()) {
            task.run();
            return true;
        }
    }

    interface LockHandle extends AutoCloseable {
        String key();

        String token();

        @Override
        void close();
    }
}
