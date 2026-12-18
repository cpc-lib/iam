package cc.ivera.iam.sharding;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SPEC §10.9.2 表分类与拓扑 Fail-Closed 校验。
 *
 * <p>分类以物理库元数据为准；全局表白名单为强约束：无分片键列且未登记白名单的表直接拒绝启动。</p>
 */
public final class ShardTopologyValidator {

    private static final Logger log = LoggerFactory.getLogger(ShardTopologyValidator.class);

    public ShardTopology resolve(ShardDataSourceRegistry registry, ShardingProperties properties) {
        Set<String> globalTables = properties.normalizedGlobalTables();
        Map<String, ShardTopologyInspector.ShardTables> snapshots = new LinkedHashMap<>();
        for (Map.Entry<String, HikariDataSource> entry : registry.physicalDataSources().entrySet()) {
            snapshots.put(entry.getKey(), ShardTopologyInspector.inspect(
                    entry.getValue(),
                    properties.getShardingColumn(),
                    properties.getMigration().getHistoryTable()));
        }
        if (snapshots.isEmpty()) {
            throw new ShardingConfigurationException("未配置任何物理分片库，无法构建分片拓扑");
        }
        if (properties.isValidateTopology()) {
            validateSchemaParity(snapshots);
            validateGlobalTables(snapshots, globalTables);
        }
        ShardTopologyInspector.ShardTables primary = snapshots.values().iterator().next();
        Set<String> shardedTables = new LinkedHashSet<>(primary.tenantTables());
        shardedTables.removeAll(globalTables);
        if (shardedTables.isEmpty()) {
            throw new ShardingConfigurationException(
                    "物理库中未发现任何含 " + properties.getShardingColumn() + " 列的分片表，拒绝以空分片规则启动");
        }
        log.info("分片拓扑解析完成，分片表 {} 张，全局表 {} 张", shardedTables.size(), globalTables.size());
        return new ShardTopology(shardedTables, globalTables);
    }

    private void validateSchemaParity(Map<String, ShardTopologyInspector.ShardTables> snapshots) {
        Map.Entry<String, ShardTopologyInspector.ShardTables> primary = snapshots.entrySet().iterator().next();
        for (Map.Entry<String, ShardTopologyInspector.ShardTables> entry : snapshots.entrySet()) {
            Set<String> missing = new LinkedHashSet<>(primary.getValue().allTables());
            missing.removeAll(entry.getValue().allTables());
            Set<String> extra = new LinkedHashSet<>(entry.getValue().allTables());
            extra.removeAll(primary.getValue().allTables());
            if (!missing.isEmpty() || !extra.isEmpty()) {
                throw new ShardingConfigurationException("物理分片库表结构不一致：分片 " + entry.getKey()
                        + " 缺少 " + missing + "，多出 " + extra + "（基准分片 " + primary.getKey() + "）");
            }
        }
    }

    private void validateGlobalTables(Map<String, ShardTopologyInspector.ShardTables> snapshots,
            Set<String> globalTables) {
        ShardTopologyInspector.ShardTables primary = snapshots.values().iterator().next();
        for (String table : globalTables) {
            if (!primary.allTables().contains(table)) {
                throw new ShardingConfigurationException(
                        "全局表白名单中的 " + table + " 在物理库中不存在，请先完成迁移或修正白名单");
            }
            if (primary.tenantTables().contains(table)) {
                throw new ShardingConfigurationException(
                        "表 " + table + " 含分片键列却被登记为全局表，分类冲突（Fail-Closed）");
            }
        }
        Set<String> unclassified = new LinkedHashSet<>(primary.allTables());
        unclassified.removeAll(primary.tenantTables());
        unclassified.removeAll(globalTables);
        if (!unclassified.isEmpty()) {
            throw new ShardingConfigurationException(
                    "以下表既无租户分片键列又未登记为全局表，将破坏租户隔离，拒绝启动: " + unclassified);
        }
    }
}
