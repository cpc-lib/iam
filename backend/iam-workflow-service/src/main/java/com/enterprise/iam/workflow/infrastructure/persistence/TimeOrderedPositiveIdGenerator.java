package com.enterprise.iam.workflow.infrastructure.persistence;

import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;

import java.time.Clock;
import java.util.Objects;

public final class TimeOrderedPositiveIdGenerator implements PositiveIdGenerator {

    private static final long EPOCH_MILLIS = 1704067200000L; // 2024-01-01T00:00:00Z
    private static final long MAX_NODE_ID = 1023L;
    private static final long MAX_SEQUENCE = 4095L;

    private final Clock clock;
    private final long nodeId;
    private long lastTimestamp = -1L;
    private long sequence = 0L;

    public TimeOrderedPositiveIdGenerator(Clock clock, int nodeId) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (nodeId < 0 || nodeId > MAX_NODE_ID) {
            throw new IllegalArgumentException("nodeId must be in range 0..1023");
        }
        this.nodeId = nodeId;
    }

    @Override
    public synchronized long nextId() {
        long timestamp = clock.millis();
        if (timestamp < lastTimestamp) {
            timestamp = lastTimestamp;
        }
        if (timestamp == lastTimestamp) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                timestamp = lastTimestamp + 1;
            }
        } else {
            sequence = 0;
        }
        lastTimestamp = timestamp;
        long id = ((timestamp - EPOCH_MILLIS) << 22) | (nodeId << 12) | sequence;
        return id <= 0 ? Math.abs(id) + 1 : id;
    }
}
