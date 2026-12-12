package cc.ivera.iam.common.core.id;

/**
 * 出站端口：有序正数 64 位 ID 生成器。
 *
 * <p>由各微服务应用层统一依赖本接口，基础设施层提供基于 {@link TimeOrderedIdSequence} 的
 * 时间有序实现，避免每个服务重复声明同构端口。
 */
public interface PositiveIdGenerator {

    long nextId();
}
