package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthPersistenceMapperXmlTest {

    private static final String RESOURCE = "mapper/AuthPersistenceMapper.xml";
    @Test
    void definesXmlStatementForEveryMapperMethod() throws Exception {
        Configuration configuration = parseMapper();

        String namespace = AuthPersistenceMapper.class.getName();
        assertThat(AuthPersistenceMapper.class.getDeclaredMethods())
                .extracting(Method::getName)
                .allSatisfy(method -> assertThat(configuration.hasStatement(namespace + "." + method)).isTrue());
    }

    @Test
    void loginLookupReadsOnlyTheLocalProjection() throws Exception {
        Configuration configuration = parseMapper();
        String statement = AuthPersistenceMapper.class.getName() + ".findLoginIdentityFromProjection";

        String sql = configuration.getMappedStatement(statement).getBoundSql(Map.of(
                "tenantCode", "acme",
                "identityType", "EMAIL",
                "identityKey", "alice@example.com")).getSql();

        assertThat(sql)
                .contains("FROM iam_auth_login_identity")
                .contains("tenant_code = ?")
                .contains("identity_type = ?")
                .contains("identity_key = ?")
                .contains("tenant_status = 'ACTIVE'")
                .contains("delete_marker = 0")
                .doesNotContain("iam_identity.", "FROM iam_tenant", "JOIN iam_user");
    }

    private static Configuration parseMapper() throws Exception {
        Configuration configuration = new Configuration();
        try (InputStream input = Resources.getResourceAsStream(RESOURCE)) {
            new XMLMapperBuilder(input, configuration, RESOURCE, configuration.getSqlFragments()).parse();
        }
        return configuration;
    }
}
