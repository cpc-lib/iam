package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies {@link IdentityPersistenceMapper} XML syntax, statement parity,
 * absence of `${}` SQL injection, and absence of cross-database SQL (DEF-004, DEF-012).
 */
class IdentityPersistenceMapperXmlTest {

    private static final String RESOURCE = "mapper/IdentityPersistenceMapper.xml";

    @Test
    void mapperXmlParsesRegistersAllStatementsAndHasNoCrossDatabaseSql() throws Exception {
        Configuration configuration = new Configuration();
        String xmlText;
        try (InputStream input = Resources.getResourceAsStream(RESOURCE)) {
            xmlText = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (InputStream input = Resources.getResourceAsStream(RESOURCE)) {
            new XMLMapperBuilder(input, configuration, RESOURCE, configuration.getSqlFragments()).parse();
        }

        String namespace = IdentityPersistenceMapper.class.getName();
        assertThat(IdentityPersistenceMapper.class.getDeclaredMethods())
                .extracting(Method::getName)
                .allSatisfy(method -> assertThat(configuration.hasStatement(namespace + "." + method))
                        .as("XML statement for %s", method)
                        .isTrue());

        // Zero string interpolation SQL injection
        assertThat(xmlText).doesNotContain("${");
        // Zero cross-database references (DEF-004)
        assertThat(xmlText).doesNotContain("iam_auth.");
        assertThat(xmlText).doesNotContain("iam_team_role");
        assertThat(xmlText).doesNotContain("iam_team_member_role");
        assertThat(xmlText).doesNotContain("iam_share_acl");
        // Must respect CHECK (active_slot IS NULL OR active_slot = 1) (DEF-083)
        assertThat(xmlText).doesNotContain("active_slot = 0");
    }
}
