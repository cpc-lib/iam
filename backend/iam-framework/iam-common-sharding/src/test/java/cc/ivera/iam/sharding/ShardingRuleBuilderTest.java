package cc.ivera.iam.sharding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.single.config.SingleRuleConfiguration;
import org.junit.jupiter.api.Test;

class ShardingRuleBuilderTest {

    @Test
    void shouldBuildTenantShardedRulesWithoutTableSharding() {
        ShardingProperties properties = properties();
        ShardTopology topology = new ShardTopology(tables("iam_user", "sys_outbox_event"), Set.of());

        Collection<RuleConfiguration> rules = ShardingRuleBuilder.build(properties, topology);

        assertThat(rules).hasSize(1);
        ShardingRuleConfiguration sharding = (ShardingRuleConfiguration) rules.iterator().next();
        assertThat(sharding.getTables()).hasSize(2);
        for (ShardingTableRuleConfiguration table : sharding.getTables()) {
            assertThat(table.getActualDataNodes())
                    .isEqualTo("ds0." + table.getLogicTable() + ",ds1." + table.getLogicTable());
            StandardShardingStrategyConfiguration databaseStrategy = (StandardShardingStrategyConfiguration) table
                    .getDatabaseShardingStrategy();
            assertThat(databaseStrategy.getShardingColumn()).isEqualTo("tenant_id");
            assertThat(databaseStrategy.getShardingAlgorithmName())
                    .isEqualTo(ShardingRuleBuilder.ALGORITHM_NAME);
            assertThat(table.getTableShardingStrategy().getShardingAlgorithmName()).isBlank();
        }
        AlgorithmConfiguration algorithm = sharding.getShardingAlgorithms().get(ShardingRuleBuilder.ALGORITHM_NAME);
        assertThat(algorithm.getType()).isEqualTo(TenantHashShardingAlgorithm.TYPE);
        assertThat(algorithm.getProps().getProperty("data-sources")).isEqualTo("ds0,ds1");
    }

    @Test
    void shouldRouteGlobalTablesToFirstShard() {
        ShardingProperties properties = properties();
        ShardTopology topology = new ShardTopology(tables("iam_user"), tables("iam_tenant"));

        Collection<RuleConfiguration> rules = ShardingRuleBuilder.build(properties, topology);

        assertThat(rules).hasSize(2);
        SingleRuleConfiguration single = (SingleRuleConfiguration) rules.stream()
                .filter(SingleRuleConfiguration.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertThat(single.getDefaultDataSource()).contains("ds0");
        assertThat(single.getTables()).containsExactly("ds0.iam_tenant");
    }

    @Test
    void shouldGenerateExplicitDataNodes() {
        assertThat(ShardingRuleBuilder.actualDataNodes(List.of("ds0", "ds1", "ds2"), "iam_role"))
                .isEqualTo("ds0.iam_role,ds1.iam_role,ds2.iam_role");
    }

    private static ShardingProperties properties() {
        ShardingProperties properties = new ShardingProperties();
        properties.setEnabled(true);
        properties.setShards(List.of(shard("ds0"), shard("ds1")));
        return properties;
    }

    private static ShardingProperties.Shard shard(String name) {
        ShardingProperties.Shard shard = new ShardingProperties.Shard();
        shard.setName(name);
        shard.setUrl("jdbc:mysql://localhost:3306/iam_" + name);
        return shard;
    }

    private static Set<String> tables(String... names) {
        return new LinkedHashSet<>(List.of(names));
    }
}
