package cc.ivera.iam.sharding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class ShardingPropertiesTest {

    @Test
    void shouldDefaultToDisabledAndTenantColumn() {
        ShardingProperties properties = new ShardingProperties();

        assertThat(properties.isEnabled()).isFalse();
        assertThat(properties.getShardingColumn()).isEqualTo("tenant_id");
        assertThat(properties.isValidateTopology()).isTrue();
        assertThat(properties.getMigration().getHistoryTable()).isEqualTo("flyway_schema_history");
        assertThat(properties.getMigration().getLocations()).containsExactly("classpath:db/migration");
    }

    @Test
    void shouldRejectLessThanTwoShards() {
        ShardingProperties properties = properties(shard("ds0"));

        assertThatThrownBy(properties::validate)
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("至少 2 个物理分片库");
    }

    @Test
    void shouldRejectDuplicatedShardName() {
        ShardingProperties properties = properties(shard("ds0"), shard("ds0"));

        assertThatThrownBy(properties::validate)
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("重复");
    }

    @Test
    void shouldRejectIllegalJdbcUrl() {
        ShardingProperties.Shard shard = shard("ds0");
        shard.setUrl("mysql://localhost/iam");

        assertThatThrownBy(() -> properties(shard, shard("ds1")).validate())
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("jdbc:");
    }

    @Test
    void shouldRejectBlankShardingColumn() {
        ShardingProperties properties = properties(shard("ds0"), shard("ds1"));
        properties.setShardingColumn(" ");

        assertThatThrownBy(properties::validate)
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("sharding-column");
    }

    @Test
    void shouldAcceptValidTopology() {
        ShardingProperties properties = properties(shard("ds0"), shard("ds1"));
        properties.setGlobalTables(List.of(" IAM_TENANT ", "iam_ui_page_schema"));

        properties.validate();

        assertThat(properties.shardNames()).containsExactly("ds0", "ds1");
        assertThat(properties.normalizedGlobalTables()).containsExactly("iam_tenant", "iam_ui_page_schema");
    }

    private static ShardingProperties properties(ShardingProperties.Shard... shards) {
        ShardingProperties properties = new ShardingProperties();
        properties.setEnabled(true);
        properties.setShards(List.of(shards));
        return properties;
    }

    private static ShardingProperties.Shard shard(String name) {
        ShardingProperties.Shard shard = new ShardingProperties.Shard();
        shard.setName(name);
        shard.setUrl("jdbc:mysql://localhost:3306/iam_" + name);
        shard.setUsername("root");
        shard.setPassword("root");
        return shard;
    }
}
