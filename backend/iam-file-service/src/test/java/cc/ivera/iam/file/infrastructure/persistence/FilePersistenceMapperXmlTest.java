package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class FilePersistenceMapperXmlTest {

    private static final String RESOURCE = "mapper/FilePersistenceMapper.xml";
    @Test
    void mapperXmlParsesAndRegistersEveryRepositoryStatement() throws Exception {
        Configuration configuration = new Configuration();
        try (InputStream input = Resources.getResourceAsStream(RESOURCE)) {
            new XMLMapperBuilder(input, configuration, RESOURCE, configuration.getSqlFragments()).parse();
        }

        String namespace = FilePersistenceMapper.class.getName();
        assertThat(FilePersistenceMapper.class.getDeclaredMethods())
                .extracting(Method::getName)
                .allSatisfy(method -> assertThat(configuration.hasStatement(namespace + "." + method)).isTrue());
    }
}
