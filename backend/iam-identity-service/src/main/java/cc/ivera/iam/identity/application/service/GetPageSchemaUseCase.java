package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;

import java.util.Optional;

public class GetPageSchemaUseCase {

    private final UiSchemaRepository uiSchemaRepository;

    public GetPageSchemaUseCase() {
        this(null);
    }

    public GetPageSchemaUseCase(UiSchemaRepository uiSchemaRepository) {
        this.uiSchemaRepository = uiSchemaRepository;
    }

    public Optional<PageSchema> getPageSchema(String pageKey) {
        if (pageKey == null || pageKey.isBlank()) {
            return Optional.empty();
        }
        if (uiSchemaRepository != null) {
            Optional<PageSchema> dbOverride = uiSchemaRepository.findPageSchema(pageKey);
            if (dbOverride.isPresent()) {
                return dbOverride;
            }
        }
        return PageSchemaCatalog.find(pageKey);
    }
}
