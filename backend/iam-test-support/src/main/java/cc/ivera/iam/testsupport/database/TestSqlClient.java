package cc.ivera.iam.testsupport.database;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 纯 JDBC 的测试 SQL 执行器，供集成测试准备数据与断言结果使用。
 * 提供与 Spring JDBC 模板一致的最小方法子集，确保服务测试模块不直接依赖 Spring JDBC。
 */
public final class TestSqlClient {

    private final DataSource dataSource;

    public TestSqlClient(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource must not be null");
    }

    public int update(String sql, Object... args) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("test SQL update failed: " + sql, exception);
        }
    }

    public void execute(String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("test SQL execution failed: " + sql, exception);
        }
    }

    public <T> T queryForObject(String sql, Class<T> type, Object... args) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("test SQL query returned no row: " + sql);
                }
                return convert(resultSet, type);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("test SQL query failed: " + sql, exception);
        }
    }

    public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            List<T> values = new ArrayList<>();
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    values.add(convert(resultSet, type));
                }
            }
            return values;
        } catch (SQLException exception) {
            throw new IllegalStateException("test SQL query failed: " + sql, exception);
        }
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
        if (args == null) {
            return;
        }
        for (int index = 0; index < args.length; index++) {
            if (args[index] instanceof byte[] bytes) {
                statement.setBytes(index + 1, bytes);
            } else {
                statement.setObject(index + 1, args[index]);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T convert(ResultSet resultSet, Class<T> type) throws SQLException {
        if (type == Long.class) {
            long value = resultSet.getLong(1);
            return resultSet.wasNull() ? null : (T) Long.valueOf(value);
        }
        if (type == Integer.class) {
            int value = resultSet.getInt(1);
            return resultSet.wasNull() ? null : (T) Integer.valueOf(value);
        }
        if (type == String.class) {
            return (T) resultSet.getString(1);
        }
        if (type == byte[].class) {
            return (T) resultSet.getBytes(1);
        }
        if (type == java.sql.Timestamp.class) {
            return (T) resultSet.getTimestamp(1);
        }
        throw new IllegalArgumentException("unsupported test SQL result type: " + type.getName());
    }
}
