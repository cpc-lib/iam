package com.enterprise.iam.identity.application.port.out;

import com.enterprise.iam.identity.domain.model.navigation.FieldSchema;
import com.enterprise.iam.identity.domain.model.navigation.PageSchema;

import java.util.Optional;

/**
 * Outbound port for loading database-driven UI PageSchema and FieldSchema overrides (DEF-010).
 */
public interface UiSchemaRepository {

    Optional<PageSchema> findPageSchema(String pageKey);

    Optional<FieldSchema> findFieldSchema(String resourceType);
}
