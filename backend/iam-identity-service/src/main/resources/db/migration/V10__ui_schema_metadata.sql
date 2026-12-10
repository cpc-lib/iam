-- DEF-010: Database-driven PageSchema and FieldSchema metadata tables (overrides static defaults at runtime)
CREATE TABLE iam_ui_page_schema (
    page_key        VARCHAR(64) NOT NULL,
    title           VARCHAR(128) NOT NULL,
    resource_type   VARCHAR(64) NOT NULL,
    operations_json JSON NOT NULL,
    columns_json    JSON NOT NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT UNSIGNED NOT NULL DEFAULT 1,
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (page_key),
    KEY idx_ui_page_schema_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_ui_field_schema (
    resource_type   VARCHAR(64) NOT NULL,
    fields_json     JSON NOT NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    version         BIGINT UNSIGNED NOT NULL DEFAULT 1,
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (resource_type),
    KEY idx_ui_field_schema_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
