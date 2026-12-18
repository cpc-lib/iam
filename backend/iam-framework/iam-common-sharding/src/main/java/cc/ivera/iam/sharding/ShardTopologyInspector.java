package cc.ivera.iam.sharding;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import javax.sql.DataSource;

/**
 * 以物理库元数据为唯一事实源，推导表分类（含/不含租户分片键）。
 */
final class ShardTopologyInspector {

    private ShardTopologyInspector() {
    }

    static ShardTables inspect(DataSource dataSource, String shardingColumn, String historyTable) {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = connection.getCatalog();
            String schema = currentSchema(connection);
            // OPT-SHARD-02: Fail-Closed reject SQL views in sharded databases to prevent hidden cross-DB view failures.
            Set<String> views = listViews(metaData, catalog, schema);
            if (!views.isEmpty()) {
                throw new ShardingConfigurationException(
                        "分片物理库检测到禁止的 SQL 视图（请改为本地投影表，参见 OPT-SHARD-02）: " + views);
            }
            Set<String> allTables = listTables(metaData, catalog, schema, historyTable);
            Set<String> tenantTables = listTenantTables(metaData, catalog, schema, shardingColumn);
            tenantTables.retainAll(allTables);
            return new ShardTables(allTables, tenantTables);
        } catch (SQLException ex) {
            throw new ShardingConfigurationException("读取物理分片库元数据失败: " + ex.getMessage(), ex);
        }
    }

    /** 限定当前 schema，避免把 information_schema 等系统表误判为业务表。 */
    private static String currentSchema(Connection connection) {
        try {
            return connection.getSchema();
        } catch (SQLException ex) {
            return null;
        }
    }

    private static Set<String> listTables(DatabaseMetaData metaData, String catalog, String schema,
            String historyTable) throws SQLException {
        String excluded = normalize(historyTable);
        Set<String> tables = new TreeSet<>();
        try (ResultSet resultSet = metaData.getTables(catalog, schema, "%", new String[] {"TABLE"})) {
            while (resultSet.next()) {
                String table = normalize(resultSet.getString("TABLE_NAME"));
                if (table.isEmpty() || table.equals(excluded)) {
                    continue;
                }
                tables.add(table);
            }
        }
        return tables;
    }

    private static Set<String> listViews(DatabaseMetaData metaData, String catalog, String schema)
            throws SQLException {
        Set<String> views = new TreeSet<>();
        try (ResultSet resultSet = metaData.getTables(catalog, schema, "%", new String[] {"VIEW"})) {
            while (resultSet.next()) {
                String view = normalize(resultSet.getString("TABLE_NAME"));
                if (!view.isEmpty()) {
                    views.add(view);
                }
            }
        }
        return views;
    }

    private static Set<String> listTenantTables(DatabaseMetaData metaData, String catalog, String schema,
            String shardingColumn) throws SQLException {
        String column = normalize(shardingColumn);
        Set<String> tables = new TreeSet<>();
        collectTenantTables(metaData, catalog, schema, null, column, tables);
        if (tables.isEmpty()) {
            collectTenantTables(metaData, catalog, schema, shardingColumn, column, tables);
            collectTenantTables(metaData, catalog, schema, shardingColumn.toUpperCase(Locale.ROOT), column, tables);
            collectTenantTables(metaData, catalog, schema, shardingColumn.toLowerCase(Locale.ROOT), column, tables);
        }
        return tables;
    }

    private static void collectTenantTables(DatabaseMetaData metaData, String catalog, String schema,
            String columnPattern, String column, Set<String> tables) throws SQLException {
        try (ResultSet resultSet = metaData.getColumns(catalog, schema, "%", columnPattern)) {
            while (resultSet.next()) {
                if (!column.equals(normalize(resultSet.getString("COLUMN_NAME")))) {
                    continue;
                }
                String table = normalize(resultSet.getString("TABLE_NAME"));
                if (!table.isEmpty()) {
                    tables.add(table);
                }
            }
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    /** 单个物理库的表分类快照。 */
    record ShardTables(Set<String> allTables, Set<String> tenantTables) {
    }
}
