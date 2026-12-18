package cc.ivera.iam.sharding;

import java.util.Map;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SPEC §10.9.5 多分片 Flyway 迁移：对每个物理分片库逐一执行同一份迁移脚本，保证表结构同构。
 */
public final class ShardSchemaMigrator {

    private static final Logger log = LoggerFactory.getLogger(ShardSchemaMigrator.class);

    public void migrate(ShardDataSourceRegistry registry, ShardingProperties properties) {
        for (Map.Entry<String, HikariDataSource> entry : registry.physicalDataSources().entrySet()) {
            MigrateResult result = configure(entry.getValue(), properties).migrate();
            log.info("分片 {} Flyway 迁移完成：执行 {} 个版本，目标版本 {}",
                    entry.getKey(), result.migrationsExecuted, result.targetSchemaVersion);
        }
    }

    /** 绑定首个分片的 Flyway 实例，用于接管 Spring 默认 Flyway 的迁移入口。 */
    public Flyway firstShardFlyway(ShardDataSourceRegistry registry, ShardingProperties properties) {
        Map.Entry<String, HikariDataSource> first = registry.physicalDataSources().entrySet().iterator().next();
        return configure(first.getValue(), properties);
    }

    private Flyway configure(HikariDataSource dataSource, ShardingProperties properties) {
        ShardingProperties.Migration migration = properties.getMigration();
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(migration.getLocations().toArray(new String[0]))
                .table(migration.getHistoryTable())
                .baselineOnMigrate(migration.isBaselineOnMigrate())
                .validateOnMigrate(true)
                .outOfOrder(false)
                .cleanDisabled(true)
                .load();
    }
}
