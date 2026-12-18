package cc.ivera.iam.sharding;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 物理分片库连接池注册表：为每个分片建立独立 Hikari 连接池，作为 ShardingSphere 的实际数据源集合。
 */
public final class ShardDataSourceRegistry implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ShardDataSourceRegistry.class);

    private final Map<String, HikariDataSource> physicalDataSources;

    private ShardDataSourceRegistry(Map<String, HikariDataSource> physicalDataSources) {
        this.physicalDataSources = physicalDataSources;
    }

    public static ShardDataSourceRegistry create(ShardingProperties properties) {
        properties.validate();
        Map<String, HikariDataSource> created = new LinkedHashMap<>();
        try {
            for (ShardingProperties.Shard shard : properties.getShards()) {
                created.put(shard.getName().trim(), build(shard));
            }
        } catch (RuntimeException ex) {
            created.values().forEach(HikariDataSource::close);
            throw ex;
        }
        log.info("分片数据源已初始化，分片集合={}", created.keySet());
        return new ShardDataSourceRegistry(created);
    }

    private static HikariDataSource build(ShardingProperties.Shard shard) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("iam-shard-" + shard.getName().trim());
        dataSource.setJdbcUrl(shard.getUrl().trim());
        if (shard.getDriverClassName() != null && !shard.getDriverClassName().isBlank()) {
            dataSource.setDriverClassName(shard.getDriverClassName().trim());
        }
        if (shard.getUsername() != null) {
            dataSource.setUsername(shard.getUsername());
        }
        if (shard.getPassword() != null) {
            dataSource.setPassword(shard.getPassword());
        }
        dataSource.setMaximumPoolSize(shard.getMaximumPoolSize());
        dataSource.setMinimumIdle(Math.min(shard.getMinimumIdle(), shard.getMaximumPoolSize()));
        dataSource.setConnectionTimeout(shard.getConnectionTimeoutMs());
        // OPT-SHARD-06: production Hikari lifecycle & leak detection parameters.
        if (shard.getMaxLifetimeMs() > 0) {
            dataSource.setMaxLifetime(shard.getMaxLifetimeMs());
        }
        if (shard.getIdleTimeoutMs() > 0) {
            dataSource.setIdleTimeout(shard.getIdleTimeoutMs());
        }
        if (shard.getKeepaliveTimeMs() > 0) {
            dataSource.setKeepaliveTime(shard.getKeepaliveTimeMs());
        }
        if (shard.getLeakDetectionThresholdMs() > 0) {
            dataSource.setLeakDetectionThreshold(shard.getLeakDetectionThresholdMs());
        }
        dataSource.setAutoCommit(true);
        dataSource.setReadOnly(false);
        return dataSource;
    }

    /** 供 ShardingSphere 构建分片数据源使用。 */
    public Map<String, DataSource> asShardingDataSourceMap() {
        return new LinkedHashMap<>(physicalDataSources);
    }

    /** 物理分片连接池（供迁移与元数据巡检直连）。 */
    public Map<String, HikariDataSource> physicalDataSources() {
        return new LinkedHashMap<>(physicalDataSources);
    }

    @Override
    public void close() {
        physicalDataSources.values().forEach(HikariDataSource::close);
    }
}
