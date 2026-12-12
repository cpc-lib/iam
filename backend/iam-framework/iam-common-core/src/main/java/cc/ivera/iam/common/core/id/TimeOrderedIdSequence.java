package cc.ivera.iam.common.core.id;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * 41-bit 毫秒时间戳 + 10-bit 节点号 + 12-bit 序列号组成的有序正数 ID 序列。
 *
 * <p>严格模式在时钟回拨、序列耗尽或时间戳越界时抛出 {@link IllegalStateException}（Fail-Closed）；
 * 宽容模式在时钟回拨时沿用上次时间戳、序列耗尽时进位到下一毫秒、结果非正时取绝对值兜底。</p>
 */
public final class TimeOrderedIdSequence {

    public static final Instant EPOCH = Instant.parse("2024-01-01T00:00:00Z");
    public static final int MAX_NODE_ID = 1_023;
    public static final int MAX_SEQUENCE = 4_095;

    private static final long EPOCH_MILLIS = EPOCH.toEpochMilli();
    private static final long MAX_ELAPSED = 1L << 41;

    private final Clock clock;
    private final int nodeId;
    private final boolean tolerant;
    private long lastTimestamp = -1;
    private int sequence;

    private TimeOrderedIdSequence(Clock clock, int nodeId, boolean tolerant) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (nodeId < 0 || nodeId > MAX_NODE_ID) {
            throw new IllegalArgumentException("nodeId must be 0.." + MAX_NODE_ID);
        }
        this.nodeId = nodeId;
        this.tolerant = tolerant;
    }

    /** 严格模式：任何时钟异常都拒绝发号，适用于对唯一性与单调性零容忍的场景。 */
    public static TimeOrderedIdSequence strict(Clock clock, int nodeId) {
        return new TimeOrderedIdSequence(clock, nodeId, false);
    }

    /** 宽容模式：时钟回拨与序列耗尽时自动推进时间戳，保证始终返回正数 ID。 */
    public static TimeOrderedIdSequence tolerateClockDrift(Clock clock, int nodeId) {
        return new TimeOrderedIdSequence(clock, nodeId, true);
    }

    public synchronized long nextId() {
        long timestamp = clock.millis();
        if (!tolerant && timestamp < EPOCH_MILLIS) {
            throw new IllegalStateException("clock precedes the ID epoch");
        }
        return tolerant ? nextTolerantId(timestamp) : nextStrictId(timestamp);
    }

    private long nextStrictId(long timestamp) {
        if (timestamp < lastTimestamp) {
            throw new IllegalStateException("clock moved backwards during ID generation");
        }
        if (timestamp == lastTimestamp) {
            if (sequence == MAX_SEQUENCE) {
                throw new IllegalStateException("ID sequence exhausted for the current millisecond");
            }
            sequence++;
        } else {
            lastTimestamp = timestamp;
            sequence = 0;
        }
        return compose(timestamp, sequence);
    }

    private long nextTolerantId(long timestamp) {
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
        return compose(timestamp, sequence);
    }

    private long compose(long timestamp, int sequenceNo) {
        long elapsed = timestamp - EPOCH_MILLIS;
        if (elapsed >= MAX_ELAPSED) {
            throw new IllegalStateException("ID timestamp exceeds the supported range");
        }
        long id = (elapsed << 22) | ((long) nodeId << 12) | sequenceNo;
        if (id > 0) {
            return id;
        }
        if (tolerant) {
            return -id + 1;
        }
        throw new IllegalStateException("generated ID is not positive");
    }
}
