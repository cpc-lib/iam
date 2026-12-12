package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.port.out.AuditArchiveWriter;
import cc.ivera.iam.audit.application.port.out.ArchiveArtifact;
import cc.ivera.iam.audit.domain.model.AuditArchiveRow;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericRecord;
import org.apache.parquet.avro.AvroParquetWriter;
import org.apache.parquet.hadoop.ParquetFileWriter;
import org.apache.parquet.hadoop.ParquetWriter;
import org.apache.parquet.hadoop.metadata.CompressionCodecName;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Serializes {@link AuditArchiveRow}s into a GZIP-compressed Parquet byte array
 * backed by {@link InMemoryOutputFile}. One instance per export; not thread-safe.
 */
final class ParquetAuditArchiveWriter implements AuditArchiveWriter {

    private final Schema schema;
    private final InMemoryOutputFile outputFile;
    private final ParquetWriter<GenericRecord> writer;
    private long rowCount;
    private boolean finished;

    ParquetAuditArchiveWriter(Schema schema) {
        this.schema = schema;
        this.outputFile = new InMemoryOutputFile();
        try {
            this.writer = AvroParquetWriter.<GenericRecord>builder(outputFile)
                    .withSchema(schema)
                    .withWriteMode(ParquetFileWriter.Mode.CREATE)
                    .withCompressionCodec(CompressionCodecName.GZIP)
                    .build();
        } catch (IOException e) {
            throw new UncheckedIOException("failed to open parquet writer", e);
        }
    }

    @Override
    public void write(AuditArchiveRow row) {
        if (finished) {
            throw new IllegalStateException("writer already finished");
        }
        GenericRecord record = new GenericData.Record(schema);
        record.put("id", row.id());
        record.put("tenant_id", row.tenantId());
        record.put("actor_id", row.actorId());
        record.put("action", row.action());
        record.put("resource_type", row.resourceType());
        record.put("resource_id", row.resourceId());
        record.put("detail", row.detail());
        record.put("trace_id", row.traceId());
        record.put("created_at", row.createdAt() == null ? null : row.createdAt().toEpochMilli());
        record.put("source_service", row.sourceService());
        record.put("source_event_id", row.sourceEventId());
        try {
            writer.write(record);
            rowCount++;
        } catch (IOException e) {
            throw new UncheckedIOException("failed to write parquet row", e);
        }
    }

    @Override
    public ArchiveArtifact finish() {
        if (finished) {
            return new ArchiveArtifact(outputFile.toByteArray(), rowCount);
        }
        finished = true;
        try {
            writer.close();
        } catch (IOException e) {
            throw new UncheckedIOException("failed to close parquet writer", e);
        }
        return new ArchiveArtifact(outputFile.toByteArray(), rowCount);
    }

    @Override
    public void close() {
        if (!finished) {
            finished = true;
            try {
                writer.close();
            } catch (IOException ignored) {
                // best-effort native GZIP Deflater cleanup on abort path (DEF-123)
            }
        }
    }
}
