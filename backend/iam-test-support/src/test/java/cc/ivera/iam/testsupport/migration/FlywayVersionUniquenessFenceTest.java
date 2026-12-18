package cc.ivera.iam.testsupport.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Enforces DEF-166: no module may ship two Flyway migrations sharing the same version
 * number. Duplicate versions crash service startup against a real database while plain
 * unit tests stay green, so the fence runs on every default {@code mvn test}.
 */
class FlywayVersionUniquenessFenceTest {

    @Test
    void everyModuleUsesUniqueFlywayVersionNumbers() {
        Path backendRoot = Path.of("").toAbsolutePath().getParent();
        assertThat(FlywayVersionUniquenessFence.scannedMigrationDirectories(backendRoot))
                .as("no migration directories discovered; the fence would silently pass")
                .isNotEmpty();
        assertThat(FlywayVersionUniquenessFence.violations(backendRoot))
                .as("duplicate Flyway version numbers crash startup on a real database (DEF-166); "
                        + "renumber the conflicting migration to the next free version")
                .isEmpty();
    }

    @Test
    void fenceFailsWhenTwoMigrationsShareAVersion(@TempDir Path tempDir) throws IOException {
        Path migrationDir = tempDir.resolve("src/main/resources/db/migration");
        Files.createDirectories(migrationDir);
        Files.writeString(migrationDir.resolve("V10__first_feature.sql"), "SELECT 1;");
        Files.writeString(migrationDir.resolve("V10__second_feature.sql"), "SELECT 2;");
        Files.writeString(migrationDir.resolve("V11__third_feature.sql"), "SELECT 3;");

        assertThat(FlywayVersionUniquenessFence.violations(tempDir))
                .hasSize(1)
                .first()
                .asString()
                .contains("version 10")
                .contains("V10__first_feature.sql")
                .contains("V10__second_feature.sql");
    }

    @Test
    void fenceIgnoresUnversionedFilesAndMissingDirectories(@TempDir Path tempDir) throws IOException {
        Path migrationDir = tempDir.resolve("src/main/resources/db/migration");
        Files.createDirectories(migrationDir);
        Files.writeString(migrationDir.resolve("V2__baseline.sql"), "SELECT 1;");
        Files.writeString(migrationDir.resolve("afterMigrate.sql"), "SELECT 1;");

        assertThat(FlywayVersionUniquenessFence.violations(tempDir)).isEmpty();
        assertThat(FlywayVersionUniquenessFence.violations(tempDir.resolve("absent-module"))).isEmpty();
    }
}
