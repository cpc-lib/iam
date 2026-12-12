package cc.ivera.iam.audit.infrastructure.archive;

import cc.ivera.iam.audit.application.port.out.ArchiveArtifact;
import cc.ivera.iam.audit.application.port.out.AuditArchiveWriter;
import cc.ivera.iam.audit.domain.model.AuditArchiveRow;
import org.apache.avro.generic.GenericRecord;
import org.apache.parquet.avro.AvroParquetReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round-trip verifies the real Parquet writer: rows written with the canonical
 * Avro schema can be read back with full fidelity, including nullable columns
 * and the millisecond timestamp logical type (DEF-052).
 */
class ParquetAuditArchiveWriterTest {

    @Test
    void writesAndReadsBackRowsIncludingNulls() throws IOException {
        ParquetAuditArchiveWriterFactory factory = new ParquetAuditArchiveWriterFactory();
        AuditArchiveWriter writer = factory.newWriter();

        Instant t1 = Instant.parse("2026-01-01T00:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T00:01:00Z");
        writer.write(new AuditArchiveRow(
                1L, 42L, 2001L, "LOGIN", "user", 2001L, "{\"ip\":\"10.0.0.1\"}", "trace-1",
                t1, "iam-auth-service", 9001L));
        writer.write(new AuditArchiveRow(
                2L, 42L, null, "DENY", "resource", null, null, null,
                t2, null, null));

        ArchiveArtifact artifact = writer.finish();
        assertThat(artifact.rowCount()).isEqualTo(2L);
        assertThat(artifact.content()).isNotEmpty();

        List<GenericRecord> readBack = readAll(artifact.content());
        assertThat(readBack).hasSize(2);

        GenericRecord first = readBack.get(0);
        assertThat(first.get("id")).isEqualTo(1L);
        assertThat(first.get("tenant_id")).isEqualTo(42L);
        assertThat(first.get("actor_id")).isEqualTo(2001L);
        assertThat(first.get("action").toString()).isEqualTo("LOGIN");
        assertThat(first.get("resource_type").toString()).isEqualTo("user");
        assertThat(first.get("resource_id")).isEqualTo(2001L);
        assertThat(first.get("detail").toString()).isEqualTo("{\"ip\":\"10.0.0.1\"}");
        assertThat(first.get("trace_id").toString()).isEqualTo("trace-1");
        assertThat(first.get("created_at")).isEqualTo(t1.toEpochMilli());
        assertThat(first.get("source_service").toString()).isEqualTo("iam-auth-service");
        assertThat(first.get("source_event_id")).isEqualTo(9001L);

        GenericRecord second = readBack.get(1);
        assertThat(second.get("id")).isEqualTo(2L);
        assertThat(second.get("actor_id")).isNull();
        assertThat(second.get("resource_id")).isNull();
        assertThat(second.get("detail")).isNull();
        assertThat(second.get("trace_id")).isNull();
        assertThat(second.get("created_at")).isEqualTo(t2.toEpochMilli());
        assertThat(second.get("source_service")).isNull();
        assertThat(second.get("source_event_id")).isNull();
    }

    @Test
    void emptyWindowProducesValidZeroRowArtifact() {
        ParquetAuditArchiveWriterFactory factory = new ParquetAuditArchiveWriterFactory();
        AuditArchiveWriter writer = factory.newWriter();

        ArchiveArtifact artifact = writer.finish();
        assertThat(artifact.rowCount()).isZero();
        assertThat(readAll(artifact.content())).isEmpty();
    }

    private static List<GenericRecord> readAll(byte[] parquetBytes) {
        List<GenericRecord> rows = new ArrayList<>();
        try (var reader = AvroParquetReader.<GenericRecord>builder(new ByteArrayInputFile(parquetBytes)).build()) {
            GenericRecord record;
            while ((record = reader.read()) != null) {
                rows.add(record);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }
}
