package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.port.out.AuditArchiveWriter;
import cc.ivera.iam.audit.application.port.out.AuditArchiveWriterFactory;
import org.apache.avro.Schema;

/**
 * Builds {@link ParquetAuditArchiveWriter}s bound to the canonical audit-log
 * Avro schema. The schema is parsed once and shared; each writer gets a fresh
 * in-memory buffer.
 */
public final class ParquetAuditArchiveWriterFactory implements AuditArchiveWriterFactory {

    private static final String SCHEMA_JSON = """
            {
              "type": "record",
              "name": "AuditLog",
              "namespace": "cc.ivera.iam.audit.archive",
              "fields": [
                { "name": "id", "type": "long" },
                { "name": "tenant_id", "type": "long" },
                { "name": "actor_id", "type": ["null", "long"], "default": null },
                { "name": "action", "type": ["null", "string"], "default": null },
                { "name": "resource_type", "type": ["null", "string"], "default": null },
                { "name": "resource_id", "type": ["null", "long"], "default": null },
                { "name": "detail", "type": ["null", "string"], "default": null },
                { "name": "trace_id", "type": ["null", "string"], "default": null },
                { "name": "created_at",
                  "type": ["null", { "type": "long", "logicalType": "timestamp-millis" }],
                  "default": null },
                { "name": "source_service", "type": ["null", "string"], "default": null },
                { "name": "source_event_id", "type": ["null", "long"], "default": null }
              ]
            }
            """;

    private final Schema schema;

    public ParquetAuditArchiveWriterFactory() {
        this.schema = new Schema.Parser().parse(SCHEMA_JSON);
    }

    @Override
    public AuditArchiveWriter newWriter() {
        return new ParquetAuditArchiveWriter(schema);
    }
}
