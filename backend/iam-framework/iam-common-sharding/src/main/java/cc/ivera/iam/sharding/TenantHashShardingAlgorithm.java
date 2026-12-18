package cc.ivera.iam.sharding;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.StandardShardingAlgorithm;

/**
 * SPEC §10.9.1 / OPT-SHARD-01 / OPT-SHARD-08 租户哈希分片算法。
 *
 * <p>默认采用 SplitMix64 64 位雪崩混合哈希映射（{@code hash-strategy=SPLITMIX64}），彻底消除
 * Snowflake ID 低 12 位常态归零在 2 的幂次分片下 100% 倾斜至 {@code ds0} 的缺陷；
 * 同时支持 {@code placement-overrides}（如 {@code 10002=ds1,10009=ds0}）定向绑定 VIP/数据驻留租户，
 * 并保留 {@code hash-strategy=LEGACY_MOD} 兼容历史直接取模部署。</p>
 *
 * <p>Fail-Closed 红线：分片键缺失或非十进制时抛异常，绝不回退到默认分片。</p>
 */
public final class TenantHashShardingAlgorithm implements StandardShardingAlgorithm<Comparable<?>> {

    /** ShardingSphere SPI 算法类型标识。 */
    public static final String TYPE = "TENANT_HASH";

    /** 算法属性键：按顺序排列的物理分片名（`ds0,ds1,...`）。 */
    public static final String DATA_SOURCES_KEY = "data-sources";

    /** 算法属性键：哈希策略（默认 SPLITMIX64，可选 LEGACY_MOD）。 */
    public static final String HASH_STRATEGY_KEY = "hash-strategy";

    /** 算法属性键：租户放置目录覆写（`tenantId=shardName,tenantId2=shardName2`）。 */
    public static final String PLACEMENT_OVERRIDES_KEY = "placement-overrides";

    public static final String STRATEGY_SPLITMIX64 = "SPLITMIX64";
    public static final String STRATEGY_LEGACY_MOD = "LEGACY_MOD";

    private List<String> dataSources = List.of();
    private String hashStrategy = STRATEGY_SPLITMIX64;
    private Map<BigInteger, String> placementOverrides = Map.of();

    @Override
    public void init(Properties props) {
        String raw = props == null ? null : props.getProperty(DATA_SOURCES_KEY);
        if (raw == null || raw.isBlank()) {
            throw new ShardingConfigurationException(
                    "TENANT_HASH 算法缺少 " + DATA_SOURCES_KEY + " 属性，无法确定物理分片集合");
        }
        List<String> names = new ArrayList<>();
        for (String item : raw.split(",")) {
            String name = item.trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        if (names.size() < 2) {
            throw new ShardingConfigurationException(
                    "TENANT_HASH 算法要求至少 2 个物理分片，当前为 " + names.size());
        }
        this.dataSources = List.copyOf(names);

        String strategyRaw = props.getProperty(HASH_STRATEGY_KEY);
        if (strategyRaw != null && !strategyRaw.isBlank()) {
            String normalized = strategyRaw.trim().toUpperCase(Locale.ROOT);
            if (!STRATEGY_SPLITMIX64.equals(normalized) && !STRATEGY_LEGACY_MOD.equals(normalized)) {
                throw new ShardingConfigurationException("不支持的分片哈希策略: " + strategyRaw);
            }
            this.hashStrategy = normalized;
        } else {
            this.hashStrategy = STRATEGY_SPLITMIX64;
        }

        String overridesRaw = props.getProperty(PLACEMENT_OVERRIDES_KEY);
        if (overridesRaw != null && !overridesRaw.isBlank()) {
            Map<BigInteger, String> parsed = new LinkedHashMap<>();
            for (String entry : overridesRaw.split(",")) {
                String trimmed = entry.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq <= 0 || eq >= trimmed.length() - 1) {
                    throw new ShardingConfigurationException("非法的 placement-overrides 项: " + trimmed);
                }
                BigInteger tenantId = toBigInteger(trimmed.substring(0, eq));
                String shard = trimmed.substring(eq + 1).trim();
                if (!this.dataSources.contains(shard)) {
                    throw new ShardingConfigurationException(
                            "placement-overrides 指定的分片 " + shard + " 不在物理分片集合 " + this.dataSources + " 内");
                }
                parsed.put(tenantId, shard);
            }
            this.placementOverrides = Map.copyOf(parsed);
        } else {
            this.placementOverrides = Map.of();
        }
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public String doSharding(Collection<String> availableTargetNames, PreciseShardingValue<Comparable<?>> shardingValue) {
        if (dataSources.isEmpty()) {
            throw new ShardingConfigurationException("TENANT_HASH 算法未初始化，拒绝路由");
        }
        BigInteger tenantId = toBigInteger(shardingValue.getValue());
        String target = placementOverrides.get(tenantId);
        if (target == null) {
            int index = STRATEGY_LEGACY_MOD.equals(hashStrategy)
                    ? routeLegacyMod(tenantId, dataSources.size())
                    : routeSplitMix64(tenantId, dataSources.size());
            target = dataSources.get(index);
        }
        if (!availableTargetNames.contains(target)) {
            throw new ShardingConfigurationException(
                    "租户分片路由目标 " + target + " 不在可用分片集合 " + availableTargetNames + " 内");
        }
        return target;
    }

    @Override
    public Collection<String> doSharding(Collection<String> availableTargetNames,
            RangeShardingValue<Comparable<?>> shardingValue) {
        return new LinkedHashSet<>(availableTargetNames);
    }

    /** OPT-SHARD-01：SplitMix64 64 位雪崩混合哈希，消除 Snowflake 低位归零导致的 2^k 分片倾斜。 */
    static int routeSplitMix64(BigInteger tenantId, int shardCount) {
        long mixed = mix64(tenantId.longValue());
        return Long.remainderUnsigned(mixed, shardCount) >= 0
                ? (int) Long.remainderUnsigned(mixed, shardCount)
                : 0;
    }

    /** 确定性 SplitMix64 finalizer（全 64 位雪崩扩散）。 */
    static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /** 兼容旧版直接取模算法（对负数亦返回非负值）。 */
    static int routeLegacyMod(BigInteger tenantId, int shardCount) {
        return tenantId.mod(BigInteger.valueOf(shardCount)).intValue();
    }

    /** 默认按 SplitMix64 路由计算分片下标。 */
    static int route(Object tenantId, int shardCount) {
        return routeSplitMix64(toBigInteger(tenantId), shardCount);
    }

    static BigInteger toBigInteger(Object tenantId) {
        if (tenantId == null) {
            throw new ShardingConfigurationException("分片键取值缺失，拒绝路由（Fail-Closed）");
        }
        if (tenantId instanceof BigInteger bigInteger) {
            return bigInteger;
        }
        if (tenantId instanceof Number number) {
            return BigInteger.valueOf(number.longValue());
        }
        String text = String.valueOf(tenantId).trim();
        if (text.isEmpty()) {
            throw new ShardingConfigurationException("分片键取值为空字符串，拒绝路由（Fail-Closed）");
        }
        try {
            return new BigInteger(text);
        } catch (NumberFormatException ex) {
            throw new ShardingConfigurationException("分片键取值非十进制整数: " + text, ex);
        }
    }
}
