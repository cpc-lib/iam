package cc.ivera.iam.sharding;

import java.util.Set;

/**
 * 启动期从物理库元数据推导出的表分类结果。
 *
 * @param shardedTables 含 tenant_id 列、按租户哈希路由的表
 * @param globalTables  无 tenant_id 列、固定单库路由的全局表
 */
public record ShardTopology(Set<String> shardedTables, Set<String> globalTables) {

    public ShardTopology {
        shardedTables = Set.copyOf(shardedTables);
        globalTables = Set.copyOf(globalTables);
    }
}
