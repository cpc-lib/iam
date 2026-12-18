package cc.ivera.iam.sharding;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * SPEC §10.9 分库分表拓扑配置（`iam.sharding.*`）。
 *
 * <p>默认 {@code enabled=false}：框架不注册任何 Bean，服务维持既有单库行为。</p>
 */
public class ShardingProperties {

    /** 是否启用分库分表。关闭时框架完全退让。 */
    private boolean enabled;

    /** 分片键列名，全平台固定为 tenant_id。 */
    private String shardingColumn = "tenant_id";

    /** 物理分片库，顺序决定 ds0 … dsN-1。 */
    private List<Shard> shards = new ArrayList<>();

    /** 无 tenant_id 列的全局表白名单，固定单库路由到第一个分片。 */
    private List<String> globalTables = new ArrayList<>();

    /** 是否执行物理库之间的表集合一致性/白名单校验。分类发现始终强制执行。 */
    private boolean validateTopology = true;

    /** OPT-SHARD-01：分片哈希策略，默认 SPLITMIX64（可选 LEGACY_MOD）。 */
    private String hashStrategy = TenantHashShardingAlgorithm.STRATEGY_SPLITMIX64;

    /** OPT-SHARD-08：租户放置目录覆写（tenantId -> shardName），支持大客户独享库或数据驻留。 */
    private Map<Long, String> placementOverrides = new LinkedHashMap<>();

    /** 多分片 Flyway 迁移配置。 */
    private Migration migration = new Migration();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getShardingColumn() {
        return shardingColumn;
    }

    public void setShardingColumn(String shardingColumn) {
        this.shardingColumn = shardingColumn;
    }

    public List<Shard> getShards() {
        return shards;
    }

    public void setShards(List<Shard> shards) {
        this.shards = shards == null ? new ArrayList<>() : shards;
    }

    public List<String> getGlobalTables() {
        return globalTables;
    }

    public void setGlobalTables(List<String> globalTables) {
        this.globalTables = globalTables == null ? new ArrayList<>() : globalTables;
    }

    public boolean isValidateTopology() {
        return validateTopology;
    }

    public void setValidateTopology(boolean validateTopology) {
        this.validateTopology = validateTopology;
    }

    public Migration getMigration() {
        return migration;
    }

    public void setMigration(Migration migration) {
        this.migration = migration == null ? new Migration() : migration;
    }

    public String getHashStrategy() {
        return hashStrategy;
    }

    public void setHashStrategy(String hashStrategy) {
        this.hashStrategy = (hashStrategy == null || hashStrategy.isBlank())
                ? TenantHashShardingAlgorithm.STRATEGY_SPLITMIX64
                : hashStrategy.trim().toUpperCase(Locale.ROOT);
    }

    public Map<Long, String> getPlacementOverrides() {
        return placementOverrides;
    }

    public void setPlacementOverrides(Map<Long, String> placementOverrides) {
        this.placementOverrides = placementOverrides == null ? new LinkedHashMap<>() : new LinkedHashMap<>(placementOverrides);
    }

    /** 序列化放置目录覆写为算法属性字符串（`tenantId=shardName,...`）。 */
    public String serializePlacementOverrides() {
        if (placementOverrides == null || placementOverrides.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Long, String> entry : placementOverrides.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue().trim());
        }
        return sb.toString();
    }

    /** 分片名列表，顺序即 `ds0 … dsN-1`。 */
    public List<String> shardNames() {
        List<String> names = new ArrayList<>(shards.size());
        for (Shard shard : shards) {
            names.add(shard == null || shard.getName() == null ? "" : shard.getName().trim());
        }
        return names;
    }

    /** 规范化后的全局表白名单（小写去重保序）。 */
    public Set<String> normalizedGlobalTables() {
        Set<String> normalized = new LinkedHashSet<>();
        for (String table : globalTables) {
            if (table == null || table.isBlank()) {
                continue;
            }
            normalized.add(table.trim().toLowerCase(Locale.ROOT));
        }
        return normalized;
    }

    /**
     * Fail-Closed 静态配置校验，任一项不满足即拒绝启动。
     */
    public void validate() {
        if (shardingColumn == null || shardingColumn.isBlank()) {
            throw new ShardingConfigurationException("iam.sharding.sharding-column 不能为空");
        }
        if (shards.size() < 2) {
            throw new ShardingConfigurationException(
                    "iam.sharding.enabled=true 要求至少 2 个物理分片库，当前为 " + shards.size());
        }
        Set<String> names = new LinkedHashSet<>();
        for (Shard shard : shards) {
            if (shard == null) {
                throw new ShardingConfigurationException("iam.sharding.shards 存在空分片定义");
            }
            String name = shard.getName() == null ? "" : shard.getName().trim();
            if (name.isEmpty()) {
                throw new ShardingConfigurationException("iam.sharding.shards[].name 不能为空");
            }
            if (!names.add(name)) {
                throw new ShardingConfigurationException("iam.sharding.shards[].name 重复: " + name);
            }
            String url = shard.getUrl() == null ? "" : shard.getUrl().trim();
            if (!url.startsWith("jdbc:")) {
                throw new ShardingConfigurationException(
                        "分片 " + name + " 的 url 必须以 jdbc: 开头，当前为: " + url);
            }
            if (shard.getMaximumPoolSize() < 1) {
                throw new ShardingConfigurationException("分片 " + name + " 的 maximum-pool-size 必须 >= 1");
            }
        }
        int configuredGlobal = 0;
        for (String table : globalTables) {
            if (table != null && !table.isBlank()) {
                configuredGlobal++;
            }
        }
        if (configuredGlobal != normalizedGlobalTables().size()) {
            throw new ShardingConfigurationException("iam.sharding.global-tables 存在空白或重复配置");
        }
    }

    /** 单个物理分片库连接配置。 */
    public static class Shard {

        private String name;

        private String url;

        private String username;

        private String password;

        /** 物理库连接池上限。 */
        private int maximumPoolSize = 10;

        private int minimumIdle = 1;

        private long connectionTimeoutMs = 3000L;

        /** OPT-SHARD-06：连接最大存活时间（默认 25 分钟，低于 MySQL 默认 wait_timeout）。 */
        private long maxLifetimeMs = 1_500_000L;

        /** OPT-SHARD-06：空闲连接超时（默认 10 分钟）。 */
        private long idleTimeoutMs = 600_000L;

        /** OPT-SHARD-06：空闲连接探活周期（默认 5 分钟）。 */
        private long keepaliveTimeMs = 300_000L;

        /** OPT-SHARD-06：连接泄漏检测阈值（0 表示关闭，生产建议 30000ms）。 */
        private long leakDetectionThresholdMs = 0L;

        /** 驱动类名，缺省由 JDBC URL 自动推导。 */
        private String driverClassName;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public int getMaximumPoolSize() {
            return maximumPoolSize;
        }

        public void setMaximumPoolSize(int maximumPoolSize) {
            this.maximumPoolSize = maximumPoolSize;
        }

        public int getMinimumIdle() {
            return minimumIdle;
        }

        public void setMinimumIdle(int minimumIdle) {
            this.minimumIdle = minimumIdle;
        }

        public long getConnectionTimeoutMs() {
            return connectionTimeoutMs;
        }

        public void setConnectionTimeoutMs(long connectionTimeoutMs) {
            this.connectionTimeoutMs = connectionTimeoutMs;
        }

        public long getMaxLifetimeMs() {
            return maxLifetimeMs;
        }

        public void setMaxLifetimeMs(long maxLifetimeMs) {
            this.maxLifetimeMs = maxLifetimeMs;
        }

        public long getIdleTimeoutMs() {
            return idleTimeoutMs;
        }

        public void setIdleTimeoutMs(long idleTimeoutMs) {
            this.idleTimeoutMs = idleTimeoutMs;
        }

        public long getKeepaliveTimeMs() {
            return keepaliveTimeMs;
        }

        public void setKeepaliveTimeMs(long keepaliveTimeMs) {
            this.keepaliveTimeMs = keepaliveTimeMs;
        }

        public long getLeakDetectionThresholdMs() {
            return leakDetectionThresholdMs;
        }

        public void setLeakDetectionThresholdMs(long leakDetectionThresholdMs) {
            this.leakDetectionThresholdMs = leakDetectionThresholdMs;
        }

        public String getDriverClassName() {
            return driverClassName;
        }

        public void setDriverClassName(String driverClassName) {
            this.driverClassName = driverClassName;
        }
    }

    /** 多分片 Flyway 迁移配置。 */
    public static class Migration {

        private List<String> locations = new ArrayList<>(List.of("classpath:db/migration"));

        private String historyTable = "flyway_schema_history";

        private boolean baselineOnMigrate;

        public List<String> getLocations() {
            return locations;
        }

        public void setLocations(List<String> locations) {
            this.locations = locations == null ? new ArrayList<>(List.of("classpath:db/migration")) : locations;
        }

        public String getHistoryTable() {
            return historyTable;
        }

        public void setHistoryTable(String historyTable) {
            this.historyTable = historyTable;
        }

        public boolean isBaselineOnMigrate() {
            return baselineOnMigrate;
        }

        public void setBaselineOnMigrate(boolean baselineOnMigrate) {
            this.baselineOnMigrate = baselineOnMigrate;
        }
    }
}
