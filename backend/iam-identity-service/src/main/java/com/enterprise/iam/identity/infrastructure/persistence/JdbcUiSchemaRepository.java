package com.enterprise.iam.identity.infrastructure.persistence;

import com.enterprise.iam.identity.application.port.out.UiSchemaRepository;
import com.enterprise.iam.identity.domain.model.navigation.FieldDefinition;
import com.enterprise.iam.identity.domain.model.navigation.FieldSchema;
import com.enterprise.iam.identity.domain.model.navigation.PageColumn;
import com.enterprise.iam.identity.domain.model.navigation.PageOperation;
import com.enterprise.iam.identity.domain.model.navigation.PageSchema;
import com.enterprise.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import com.enterprise.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper.UiFieldSchemaRow;
import com.enterprise.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper.UiPageSchemaRow;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * MyBatis-backed {@link UiSchemaRepository} loading active UI metadata overrides from
 * {@code iam_ui_page_schema} and {@code iam_ui_field_schema} (DEF-010).
 */
public final class JdbcUiSchemaRepository implements UiSchemaRepository {

    private static final Logger log = LoggerFactory.getLogger(JdbcUiSchemaRepository.class);

    private static final TypeReference<List<PageOperation>> OPERATIONS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<PageColumn>> COLUMNS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<FieldDefinition>> FIELDS_TYPE = new TypeReference<>() {};

    private final IdentityPersistenceMapper mapper;
    private final ObjectMapper objectMapper;

    public JdbcUiSchemaRepository(IdentityPersistenceMapper mapper, ObjectMapper objectMapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public Optional<PageSchema> findPageSchema(String pageKey) {
        if (pageKey == null || pageKey.isBlank()) {
            return Optional.empty();
        }
        try {
            UiPageSchemaRow row = mapper.selectUiPageSchemaByKey(pageKey.trim());
            if (row == null) {
                return Optional.empty();
            }
            List<PageOperation> ops = row.operationsJson() == null || row.operationsJson().isBlank()
                    ? List.of()
                    : objectMapper.readValue(row.operationsJson(), OPERATIONS_TYPE);
            List<PageColumn> cols = row.columnsJson() == null || row.columnsJson().isBlank()
                    ? List.of()
                    : objectMapper.readValue(row.columnsJson(), COLUMNS_TYPE);
            return Optional.of(new PageSchema(row.pageKey(), row.title(), row.resourceType(), ops, cols));
        } catch (Exception ex) {
            log.warn("Failed to load DB UiPageSchema for pageKey={}, falling back to default catalog", pageKey, ex);
            return Optional.empty();
        }
    }

    @Override
    public Optional<FieldSchema> findFieldSchema(String resourceType) {
        if (resourceType == null || resourceType.isBlank()) {
            return Optional.empty();
        }
        String normalized = resourceType.trim().toUpperCase(Locale.ROOT);
        try {
            UiFieldSchemaRow row = mapper.selectUiFieldSchemaByResourceType(normalized);
            if (row == null) {
                return Optional.empty();
            }
            List<FieldDefinition> fields = row.fieldsJson() == null || row.fieldsJson().isBlank()
                    ? List.of()
                    : objectMapper.readValue(row.fieldsJson(), FIELDS_TYPE);
            return Optional.of(new FieldSchema(row.resourceType(), fields));
        } catch (Exception ex) {
            log.warn("Failed to load DB UiFieldSchema for resourceType={}, falling back to default catalog", normalized, ex);
            return Optional.empty();
        }
    }
}
