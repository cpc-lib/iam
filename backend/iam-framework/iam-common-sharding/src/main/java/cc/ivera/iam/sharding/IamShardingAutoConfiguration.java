package cc.ivera.iam.sharding;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Properties;

import javax.sql.DataSource;

import org.apache.shardingsphere.driver.api.ShardingSphereDataSourceFactory;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * SPEC §10.9 分库分表自动装配。
 *
 * <p>默认 {@code iam.sharding.enabled=false}，此时本自动配置整体退让，服务保持单库行为与既有测试形态。
 * 启用后按「多分片 Flyway 迁移 → 表分类拓扑校验 → 构建 ShardingSphere 分片数据源」顺序 Fail-Closed 启动。</p>
 */
@AutoConfiguration(
        before = DataSourceAutoConfiguration.class,
        beforeName = "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration")
@ConditionalOnClass(DataSource.class)
@ConditionalOnProperty(prefix = "iam.sharding", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(ShardingProperties.class)
public class IamShardingAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(IamShardingAutoConfiguration.class);

    @Bean(name = "iamShardDataSourceRegistry", destroyMethod = "close")
    public ShardDataSourceRegistry iamShardDataSourceRegistry(ShardingProperties properties) {
        return ShardDataSourceRegistry.create(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public ShardTopologyValidator shardTopologyValidator() {
        return new ShardTopologyValidator();
    }

    @Bean(name = "dataSource")
    @Primary
    public DataSource dataSource(ShardingProperties properties,
            ShardDataSourceRegistry registry,
            ShardTopologyValidator topologyValidator,
            ObjectProvider<ShardSchemaMigrator> schemaMigrator) throws SQLException {
        schemaMigrator.ifAvailable(migrator -> migrator.migrate(registry, properties));
        ShardTopology topology = topologyValidator.resolve(registry, properties);
        Collection<RuleConfiguration> rules = ShardingRuleBuilder.build(properties, topology);
        DataSource dataSource = ShardingSphereDataSourceFactory.createDataSource(
                registry.asShardingDataSourceMap(), rules, new Properties());
        log.info("分片数据源已启用：分片键={}，分片={}，分片表={}，全局表={}，事务模式=LOCAL",
                properties.getShardingColumn(), properties.shardNames(),
                topology.shardedTables().size(), topology.globalTables());
        return dataSource;
    }

    /**
     * SPEC §10.9.5：分片场景下由框架接管 Flyway。
     *
     * <p>逐个分片迁移在 {@link #dataSource} 构建阶段已先行完成；此处提供的 `flyway` Bean 用于接管
     * Spring 默认 Flyway 的迁移入口，避免其对分片逻辑数据源重复执行迁移。</p>
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.flywaydb.core.Flyway")
    static class ShardingMigrationConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public ShardSchemaMigrator shardSchemaMigrator() {
            return new ShardSchemaMigrator();
        }

        @Bean(name = "flyway")
        @ConditionalOnMissingBean(org.flywaydb.core.Flyway.class)
        public org.flywaydb.core.Flyway iamShardingFlyway(ShardDataSourceRegistry registry,
                ShardingProperties properties) {
            return new ShardSchemaMigrator().firstShardFlyway(registry, properties);
        }

        /**
         * OPT-SHARD-06: 禁止 Spring Boot 的 FlywayMigrationInitializer 对 ds0 二次触发 migrate()，
         * 所有物理分片迁移已在 dataSource 构建前由 ShardSchemaMigrator 统一完成。
         */
        @Bean
        @ConditionalOnClass(name = "org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy")
        @ConditionalOnMissingBean
        public org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy iamShardingNoopFlywayMigrationStrategy() {
            return flyway -> {
                // Intentionally no-op: ShardSchemaMigrator already migrated all physical shards.
            };
        }
    }
}
