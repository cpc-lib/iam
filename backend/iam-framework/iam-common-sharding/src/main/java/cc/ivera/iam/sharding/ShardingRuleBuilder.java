package cc.ivera.iam.sharding;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.NoneShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.single.config.SingleRuleConfiguration;

/**
 * SPEC §10.9.1 / §10.9.2 分片规则构建器：逻辑表名不变，仅按 tenant_id 做库级路由。
 */
public final class ShardingRuleBuilder {

    /** 分片算法在规则中的逻辑名。 */
    public static final String ALGORITHM_NAME = "iam-tenant-hash";

    private ShardingRuleBuilder() {
    }

    public static Collection<RuleConfiguration> build(ShardingProperties properties, ShardTopology topology) {
        List<String> dataSources = properties.shardNames();
        List<RuleConfiguration> rules = new ArrayList<>(2);
        rules.add(buildShardingRule(properties, topology, dataSources));
        if (!topology.globalTables().isEmpty()) {
            rules.add(new SingleRuleConfiguration(globalDataNodes(topology, dataSources.get(0)), dataSources.get(0)));
        }
        return rules;
    }

    /** 全局表固定落在首个分片，配置形式必须为 `ds0.<table>`。 */
    private static Collection<String> globalDataNodes(ShardTopology topology, String dataSource) {
        List<String> nodes = new ArrayList<>(topology.globalTables().size());
        for (String table : topology.globalTables()) {
            nodes.add(dataSource + "." + table);
        }
        return nodes;
    }

    private static ShardingRuleConfiguration buildShardingRule(ShardingProperties properties, ShardTopology topology,
            List<String> dataSources) {
        ShardingRuleConfiguration sharding = new ShardingRuleConfiguration();
        Properties algorithmProperties = new Properties();
        algorithmProperties.setProperty(TenantHashShardingAlgorithm.DATA_SOURCES_KEY, String.join(",", dataSources));
        algorithmProperties.setProperty(TenantHashShardingAlgorithm.HASH_STRATEGY_KEY, properties.getHashStrategy());
        String serializedOverrides = properties.serializePlacementOverrides();
        if (!serializedOverrides.isEmpty()) {
            algorithmProperties.setProperty(TenantHashShardingAlgorithm.PLACEMENT_OVERRIDES_KEY, serializedOverrides);
        }
        sharding.setShardingAlgorithms(Map.of(ALGORITHM_NAME,
                new AlgorithmConfiguration(TenantHashShardingAlgorithm.TYPE, algorithmProperties)));
        StandardShardingStrategyConfiguration databaseStrategy = new StandardShardingStrategyConfiguration(
                properties.getShardingColumn(), ALGORITHM_NAME);
        NoneShardingStrategyConfiguration tableStrategy = new NoneShardingStrategyConfiguration();
        List<ShardingTableRuleConfiguration> tableRules = new ArrayList<>(topology.shardedTables().size());
        for (String table : topology.shardedTables()) {
            ShardingTableRuleConfiguration rule = new ShardingTableRuleConfiguration(table,
                    actualDataNodes(dataSources, table));
            rule.setDatabaseShardingStrategy(databaseStrategy);
            rule.setTableShardingStrategy(tableStrategy);
            tableRules.add(rule);
        }
        sharding.setTables(tableRules);
        // OPT-SHARD-04: register all tenant-sharded tables as co-located binding tables to avoid N*N JOIN routing.
        if (topology.shardedTables().size() >= 2) {
            sharding.setBindingTableGroups(List.of(new ShardingTableReferenceRuleConfiguration(
                    "iam_tenant_binding", String.join(",", topology.shardedTables()))));
        }
        return sharding;
    }

    /** 生成显式数据节点清单，例如 `ds0.iam_user,ds1.iam_user`（不做同库分表）。 */
    static String actualDataNodes(List<String> dataSources, String table) {
        List<String> nodes = new ArrayList<>(dataSources.size());
        for (String dataSource : dataSources) {
            nodes.add(dataSource + "." + table);
        }
        return String.join(",", nodes);
    }
}
