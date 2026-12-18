package cc.ivera.iam.sharding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.shardingsphere.driver.api.ShardingSphereDataSourceFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 以两个真实 H2 物理库验证 SPEC §10.9 的租户哈希路由、全局表单库路由与单分片本地事务。
 */
class TenantShardRoutingH2Test {

    private ShardDataSourceRegistry registry;

    private DataSource shardedDataSource;

    @BeforeEach
    void setUp() throws SQLException {
        ShardingProperties properties = new ShardingProperties();
        properties.setEnabled(true);
        properties.setGlobalTables(List.of("iam_tenant"));
        String base = "iam_shard_" + UUID.randomUUID().toString().replace("-", "");
        properties.setShards(List.of(shard("ds0", base + "_0"), shard("ds1", base + "_1")));
        registry = ShardDataSourceRegistry.create(properties);
        for (HikariDataSource dataSource : registry.physicalDataSources().values()) {
            execute(dataSource, "CREATE TABLE iam_user (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                    + " username VARCHAR(64))");
            execute(dataSource, "CREATE TABLE iam_tenant (id BIGINT PRIMARY KEY, tenant_code VARCHAR(64))");
        }
        shardedDataSource = build(properties);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.close();
        }
    }

    @Test
    void shouldRouteTenantWritesToHashedShard() throws SQLException {
        execute(shardedDataSource, "INSERT INTO iam_user (id, tenant_id, username) VALUES (1, 100, 'a')");
        execute(shardedDataSource, "INSERT INTO iam_user (id, tenant_id, username) VALUES (2, 101, 'b')");
        execute(shardedDataSource, "INSERT INTO iam_user (id, tenant_id, username) VALUES (3, 102, 'c')");
        execute(shardedDataSource, "INSERT INTO iam_user (id, tenant_id, username) VALUES (4, 103, 'd')");

        String ds100 = TenantHashShardingAlgorithm.route(100L, 2) == 0 ? "ds0" : "ds1";
        String ds101 = TenantHashShardingAlgorithm.route(101L, 2) == 0 ? "ds0" : "ds1";
        assertThat(count(physical("ds0"), "SELECT COUNT(*) FROM iam_user")
                + count(physical("ds1"), "SELECT COUNT(*) FROM iam_user")).isEqualTo(4);
        assertThat(count(physical(ds100), "SELECT COUNT(*) FROM iam_user WHERE tenant_id = 100")).isEqualTo(1);
        assertThat(count(physical(ds101), "SELECT COUNT(*) FROM iam_user WHERE tenant_id = 101")).isEqualTo(1);
        assertThat(count(shardedDataSource, "SELECT COUNT(*) FROM iam_user WHERE tenant_id = 101")).isEqualTo(1);
        assertThat(count(shardedDataSource, "SELECT COUNT(*) FROM iam_user")).isEqualTo(4);
    }

    @Test
    void shouldRoutePreparedStatementParameterByTenantId() throws SQLException {
        try (Connection connection = shardedDataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO iam_user (id, tenant_id, username) VALUES (?, ?, ?)")) {
            statement.setLong(1, 10L);
            statement.setLong(2, 101L);
            statement.setString(3, "param");
            statement.executeUpdate();
        }

        String targetDs = TenantHashShardingAlgorithm.route(101L, 2) == 0 ? "ds0" : "ds1";
        String otherDs = "ds0".equals(targetDs) ? "ds1" : "ds0";
        assertThat(count(physical(targetDs), "SELECT COUNT(*) FROM iam_user WHERE id = 10")).isEqualTo(1);
        assertThat(count(physical(otherDs), "SELECT COUNT(*) FROM iam_user")).isZero();
    }

    @Test
    void shouldKeepSameTenantTransactionOnSingleShard() throws SQLException {
        try (Connection connection = shardedDataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO iam_user (id, tenant_id, username) VALUES (20, 100, 'tx1')");
                statement.executeUpdate("INSERT INTO iam_user (id, tenant_id, username) VALUES (21, 100, 'tx2')");
            }
            connection.rollback();
        }

        assertThat(count(physical("ds0"), "SELECT COUNT(*) FROM iam_user")).isZero();
        assertThat(count(physical("ds1"), "SELECT COUNT(*) FROM iam_user")).isZero();
    }

    @Test
    void shouldCommitSameTenantTransactionOnSingleShard() throws SQLException {
        try (Connection connection = shardedDataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO iam_user (id, tenant_id, username) VALUES (30, 101, 'c1')");
                statement.executeUpdate("INSERT INTO iam_user (id, tenant_id, username) VALUES (31, 101, 'c2')");
            }
            connection.commit();
        }

        assertThat(count(physical("ds1"), "SELECT COUNT(*) FROM iam_user WHERE tenant_id = 101")).isEqualTo(2);
        assertThat(count(physical("ds0"), "SELECT COUNT(*) FROM iam_user")).isZero();
    }

    @Test
    void shouldRouteGlobalTableToFirstShardOnly() throws SQLException {
        execute(shardedDataSource, "INSERT INTO iam_tenant (id, tenant_code) VALUES (1, 'tenant-a')");

        assertThat(count(physical("ds0"), "SELECT COUNT(*) FROM iam_tenant")).isEqualTo(1);
        assertThat(count(physical("ds1"), "SELECT COUNT(*) FROM iam_tenant")).isZero();
        assertThat(count(shardedDataSource, "SELECT COUNT(*) FROM iam_tenant")).isEqualTo(1);
    }

    @Test
    void shouldFailClosedForTableWithoutTenantColumn() throws SQLException {
        ShardingProperties properties = new ShardingProperties();
        properties.setEnabled(true);
        String base = "iam_guard_" + UUID.randomUUID().toString().replace("-", "");
        properties.setShards(List.of(shard("ds0", base + "_0"), shard("ds1", base + "_1")));
        ShardDataSourceRegistry guarded = ShardDataSourceRegistry.create(properties);
        try {
            for (HikariDataSource dataSource : guarded.physicalDataSources().values()) {
                execute(dataSource, "CREATE TABLE iam_user (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL)");
                execute(dataSource, "CREATE TABLE iam_legacy (id BIGINT PRIMARY KEY)");
            }

            assertThatThrownBy(() -> new ShardTopologyValidator().resolve(guarded, properties))
                    .isInstanceOf(ShardingConfigurationException.class)
                    .hasMessageContaining("iam_legacy");
        } finally {
            guarded.close();
        }
    }

    private DataSource build(ShardingProperties properties) throws SQLException {
        ShardTopology topology = new ShardTopologyValidator().resolve(registry, properties);
        return ShardingSphereDataSourceFactory.createDataSource(
                registry.asShardingDataSourceMap(), ShardingRuleBuilder.build(properties, topology), new Properties());
    }

    private DataSource physical(String name) {
        return registry.physicalDataSources().get(name);
    }

    private static void execute(DataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long count(DataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    private static ShardingProperties.Shard shard(String name, String database) {
        ShardingProperties.Shard shard = new ShardingProperties.Shard();
        shard.setName(name);
        shard.setUrl("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");
        shard.setUsername("sa");
        shard.setPassword("");
        return shard;
    }
}
