package cc.ivera.iam.testsupport.migration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Build-time fence (DEF-166): within every module's {@code db/migration} directory each
 * Flyway version number may be used by at most one {@code V<N>__*.sql} file. Duplicate
 * versions make Flyway abort service startup against a real database
 * ("Found more than one migration with version N"), which plain unit tests cannot catch.
 */
public final class FlywayVersionUniquenessFence {

    private static final Pattern VERSIONED_MIGRATION = Pattern.compile("^V(\\d+)__.+\\.sql$");

    private FlywayVersionUniquenessFence() {
    }

    /** Scans every {@code src/main/resources/db/migration} directory below {@code backendRoot}. */
    public static List<String> violations(Path backendRoot) {
        List<String> violations = new ArrayList<>();
        for (Path migrationDir : scannedMigrationDirectories(backendRoot)) {
            violations.addAll(violationsIn(migrationDir));
        }
        return violations;
    }

    /** Every migration directory the fence would scan, exposed so tests can guard against silent passes. */
    public static List<Path> scannedMigrationDirectories(Path backendRoot) {
        return migrationDirectories(backendRoot);
    }

    /** Reports every version number claimed by more than one migration file in {@code migrationDir}. */
    public static List<String> violationsIn(Path migrationDir) {
        if (!Files.isDirectory(migrationDir)) {
            return List.of();
        }
        Map<Integer, List<String>> filesByVersion = new TreeMap<>();
        try (Stream<Path> stream = Files.list(migrationDir)) {
            stream.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .sorted()
                    .forEach(name -> {
                        Matcher matcher = VERSIONED_MIGRATION.matcher(name);
                        if (matcher.matches()) {
                            filesByVersion
                                    .computeIfAbsent(Integer.parseInt(matcher.group(1)), v -> new ArrayList<>())
                                    .add(name);
                        }
                    });
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to scan migrations below " + migrationDir, ex);
        }
        return filesByVersion.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> migrationDir + " -> version " + entry.getKey()
                        + " claimed by " + String.join(", ", entry.getValue()))
                .collect(Collectors.toList());
    }

    private static List<Path> migrationDirectories(Path backendRoot) {
        if (!Files.isDirectory(backendRoot)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(backendRoot)) {
            return stream.filter(Files::isDirectory)
                    .filter(path -> normalize(path).endsWith("src/main/resources/db/migration"))
                    .sorted(Comparator.comparing(FlywayVersionUniquenessFence::normalize))
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to walk " + backendRoot, ex);
        }
    }

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }
}
