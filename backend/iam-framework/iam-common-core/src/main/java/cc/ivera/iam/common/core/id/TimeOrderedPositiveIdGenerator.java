package cc.ivera.iam.common.core.id;

import java.time.Clock;

/**
 * 有序正数 ID 生成器适配器：发号算法统一由 {@link TimeOrderedIdSequence} 提供。
 *
 * <p>默认采用严格时钟回拨校验；确需容忍轻微回拨的服务（如工作流引擎）使用
 * {@link #tolerateClockDrift(Clock, int)} 构造。
 */
public final class TimeOrderedPositiveIdGenerator implements PositiveIdGenerator {

    private final TimeOrderedIdSequence sequence;

    public TimeOrderedPositiveIdGenerator(Clock clock, int nodeId) {
        this(TimeOrderedIdSequence.strict(clock, nodeId));
    }

    private TimeOrderedPositiveIdGenerator(TimeOrderedIdSequence sequence) {
        this.sequence = sequence;
    }

    /** 构造容忍轻微时钟回拨的发号器。 */
    public static TimeOrderedPositiveIdGenerator tolerateClockDrift(Clock clock, int nodeId) {
        return new TimeOrderedPositiveIdGenerator(TimeOrderedIdSequence.tolerateClockDrift(clock, nodeId));
    }

    @Override
    public long nextId() {
        return sequence.nextId();
    }
}
