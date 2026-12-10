package com.enterprise.iam.workflow.infrastructure.persistence;

import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies XML mapper parsing, interface statement parity, zero `${}` interpolation,
 * and pagination/cap guardrails in {@code iam-workflow-service} (DEF-009, DEF-012).
 */
class WorkflowPersistenceMapperXmlTest {

    @Test
    void workflowPersistenceMapperXmlMatchesInterfaceAndEnforcesSafeSql() throws Exception {
        verifyMapper(WorkflowPersistenceMapper.class, "mapper/WorkflowPersistenceMapper.xml");
    }

    @Test
    void nativeEnginePersistenceMapperXmlMatchesInterfaceAndEnforcesSafeSql() throws Exception {
        verifyMapper(NativeEnginePersistenceMapper.class, "mapper/NativeEnginePersistenceMapper.xml");
    }

    private static void verifyMapper(Class<?> mapperClass, String resource) throws Exception {
        Configuration configuration = new Configuration();
        String xmlText;
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            xmlText = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }

        String namespace = mapperClass.getName();
        assertThat(mapperClass.getDeclaredMethods())
                .extracting(Method::getName)
                .allSatisfy(method -> assertThat(configuration.hasStatement(namespace + "." + method))
                        .as("XML statement for %s.%s", mapperClass.getSimpleName(), method)
                        .isTrue());

        assertThat(xmlText).doesNotContain("${");
        assertThat(xmlText).contains("LIMIT");
    }
}
