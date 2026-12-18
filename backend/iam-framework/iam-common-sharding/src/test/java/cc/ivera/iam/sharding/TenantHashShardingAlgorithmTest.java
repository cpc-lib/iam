package cc.ivera.iam.sharding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Properties;

import org.apache.shardingsphere.infra.datanode.DataNodeInfo;
import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.junit.jupiter.api.Test;

class TenantHashShardingAlgorithmTest {

    private static final List<String> SHARDS = List.of("ds0", "ds1", "ds2");

    @Test
    void shouldRouteByTenantIdLegacyModWhenExplicitlyConfigured() {
        TenantHashShardingAlgorithm algorithm = algorithm(TenantHashShardingAlgorithm.STRATEGY_LEGACY_MOD);

        assertThat(route(algorithm, 100L)).isEqualTo("ds1");
        assertThat(route(algorithm, 101L)).isEqualTo("ds2");
        assertThat(route(algorithm, 102L)).isEqualTo("ds0");
        assertThat(route(algorithm, 103L)).isEqualTo("ds1");
    }

    @Test
    void shouldDistributeSnowflakeIdsEvenlyAcrossPowerOfTwoShardsWithSplitMix64() {
        // OPT-SHARD-01: real Snowflake IDs with sequence=0 (multiples of 4096) previously hit ds0 100% under raw mod.
        int[] shardCounts = {2, 4, 8, 16};
        for (int n : shardCounts) {
            int[] buckets = new int[n];
            int total = 100_000;
            for (int ms = 1; ms <= total; ms++) {
                long snowflakeId = (((long) ms) << 22) | (1L << 12); // sequence == 0
                int idx = TenantHashShardingAlgorithm.route(snowflakeId, n);
                buckets[idx]++;
            }
            double expected = (double) total / n;
            for (int b = 0; b < n; b++) {
                double skew = Math.abs(buckets[b] - expected) / expected;
                assertThat(skew)
                        .as("N=%d bucket=%d count=%d expected=%.1f", n, b, buckets[b], expected)
                        .isLessThan(0.03);
            }
        }
    }

    @Test
    void shouldHonorPlacementOverridesForDedicatedOrResidencyTenants() {
        TenantHashShardingAlgorithm algorithm = new TenantHashShardingAlgorithm();
        Properties properties = new Properties();
        properties.setProperty("data-sources", String.join(",", SHARDS));
        properties.setProperty("placement-overrides", "999999=ds2");
        algorithm.init(properties);

        assertThat(route(algorithm, 999999L)).isEqualTo("ds2");
    }

    @Test
    void shouldRouteStringAndBigIntegerTenantIdIdentically() {
        TenantHashShardingAlgorithm algorithm = algorithm();
        String expected = route(algorithm, 101L);

        assertThat(route(algorithm, "101")).isEqualTo(expected);
        assertThat(route(algorithm, new java.math.BigInteger("101"))).isEqualTo(expected);
    }

    @Test
    void shouldRouteNegativeTenantIdToNonNegativeShard() {
        TenantHashShardingAlgorithm algorithm = algorithm();

        assertThat(SHARDS).contains(route(algorithm, -1L));
    }

    @Test
    void shouldFailClosedWhenTenantIdMissing() {
        TenantHashShardingAlgorithm algorithm = algorithm();

        assertThatThrownBy(() -> route(algorithm, null))
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("分片键取值缺失");
    }

    @Test
    void shouldFailClosedWhenTenantIdNotDecimal() {
        TenantHashShardingAlgorithm algorithm = algorithm();

        assertThatThrownBy(() -> route(algorithm, "tenant-a"))
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("非十进制整数");
    }

    @Test
    void shouldFailClosedWhenTargetShardUnavailable() {
        TenantHashShardingAlgorithm algorithm = algorithm(TenantHashShardingAlgorithm.STRATEGY_LEGACY_MOD);

        assertThatThrownBy(() -> algorithm.doSharding(List.of("ds0", "ds1"),
                new PreciseShardingValue<>("iam_user", "tenant_id", DATA_NODE_INFO, 101L)))
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("不在可用分片集合");
    }

    @Test
    void shouldFailClosedWithoutDataSourceProperty() {
        assertThatThrownBy(() -> new TenantHashShardingAlgorithm().init(new Properties()))
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("data-sources");
    }

    @Test
    void shouldFailClosedWithSingleDataSource() {
        Properties properties = new Properties();
        properties.setProperty("data-sources", "ds0");

        assertThatThrownBy(() -> new TenantHashShardingAlgorithm().init(properties))
                .isInstanceOf(ShardingConfigurationException.class)
                .hasMessageContaining("至少 2 个物理分片");
    }

    private static final DataNodeInfo DATA_NODE_INFO = new DataNodeInfo("ds", 1, '0');

    private static TenantHashShardingAlgorithm algorithm() {
        return algorithm(TenantHashShardingAlgorithm.STRATEGY_SPLITMIX64);
    }

    private static TenantHashShardingAlgorithm algorithm(String strategy) {
        TenantHashShardingAlgorithm algorithm = new TenantHashShardingAlgorithm();
        Properties properties = new Properties();
        properties.setProperty("data-sources", String.join(",", SHARDS));
        properties.setProperty("hash-strategy", strategy);
        algorithm.init(properties);
        return algorithm;
    }

    private static String route(TenantHashShardingAlgorithm algorithm, Object tenantId) {
        return algorithm.doSharding(SHARDS,
                new PreciseShardingValue<>("iam_user", "tenant_id", DATA_NODE_INFO, (Comparable<?>) toComparable(tenantId)));
    }

    @SuppressWarnings("unchecked")
    private static Comparable<?> toComparable(Object value) {
        return (Comparable<?>) value;
    }
}
