package cc.ivera.iam.authorization.infrastructure.persistence;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Guards the cross-database contract of {@code sys_outbox_event}: the relay in
 * {@code iam-outbox-spring-boot-starter} assumes the same integrity constraints in every
 * service schema, so the constraint set must not drift between iam_auth, iam_sharing,
 * iam_authorization and iam_identity.
 */
class OutboxSchemaParityTest {

    private static final String OUTBOX_TABLE = "sys_outbox_event";
    private static final Set<String> EXPECTED_CONSTRAINTS = Set.of(
            "ck_outbox_status",
            "ck_outbox_claim_pair",
            "ck_outbox_published_at",
            "ck_outbox_retry_count");
    private static final Pattern CONSTRAINT_PATTERN =
            Pattern.compile("CONSTRAINT\\s+`?(ck_outbox_[a-z_]+)`?\\s+CHECK\\s*\\(", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIGRATION_VERSION = Pattern.compile("^V(\\d+)__");

    @Test
    void outboxConstraintsStayIdenticalAcrossServiceSchemas() throws IOException {
        Path repositoryRoot = locateRepositoryRoot();
        assumeTrue(repositoryRoot != null, "repository root not found; skipping cross-module parity check");

        Map<String, String> auth = constraintsOf(repositoryRoot.resolve("backend/iam-auth-service"));
        Map<String, String> sharing = constraintsOf(repositoryRoot.resolve("backend/iam-sharing-service"));
        Map<String, String> authorization = constraintsOf(repositoryRoot.resolve("backend/iam-authorization-service"));
        Map<String, String> identity = constraintsOf(repositoryRoot.resolve("backend/iam-identity-service"));

        assertThat(auth.keySet()).containsExactlyInAnyOrderElementsOf(EXPECTED_CONSTRAINTS);
        assertThat(sharing.keySet()).containsExactlyInAnyOrderElementsOf(EXPECTED_CONSTRAINTS);
        assertThat(identity.keySet()).containsExactlyInAnyOrderElementsOf(EXPECTED_CONSTRAINTS);
        assertThat(authorization).isEqualTo(auth).isEqualTo(sharing);
        assertThat(identity).isEqualTo(auth);
    }

    private Map<String, String> constraintsOf(Path serviceModule) throws IOException {
        Path migrationDirectory = serviceModule.resolve("src/main/resources/db/migration");
        assumeTrue(Files.isDirectory(migrationDirectory), "missing migrations in " + serviceModule);

        StringBuilder sql = new StringBuilder();
        try (Stream<Path> files = Files.list(migrationDirectory)) {
            // 必须按 Flyway 的数值版本序读取：字典序会把 V12/V13 排在 V2 之前，
            // 导致"重建约束"的迁移被更早的建表语句反向覆盖，误判跨库不一致。
            List<Path> migrations = files
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(OutboxSchemaParityTest::migrationVersion)
                            .thenComparing(path -> path.getFileName().toString()))
                    .toList();
            for (Path migration : migrations) {
                sql.append(Files.readString(migration, StandardCharsets.UTF_8)).append('\n');
            }
        }
        // The outbox DDL may be restated verbatim by other services; constraint names are
        // table-scoped (ck_outbox_*), so they can be collected across every migration
        // regardless of the file ordering Flyway applies them in.
        int tableStart = sql.indexOf("CREATE TABLE " + OUTBOX_TABLE);
        assertThat(tableStart)
                .as("sys_outbox_event must be created by %s", serviceModule.getFileName())
                .isGreaterThanOrEqualTo(0);

        Map<String, String> constraints = new LinkedHashMap<>();
        collect(sql, constraints);
        return constraints;
    }

    private static int migrationVersion(Path path) {
        Matcher matcher = MIGRATION_VERSION.matcher(path.getFileName().toString());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
    }

    private void collect(StringBuilder sql, Map<String, String> target) {        Matcher matcher = CONSTRAINT_PATTERN.matcher(sql);
        while (matcher.find()) {
            int expressionStart = matcher.end() - 1;
            int expressionEnd = matchingParenthesis(sql, expressionStart);
            target.put(matcher.group(1).toLowerCase(), normalize(sql.substring(expressionStart, expressionEnd + 1)));
        }
    }

    private int matchingParenthesis(CharSequence text, int openingIndex) {
        int depth = 0;
        for (int index = openingIndex; index < text.length(); index++) {
            char current = text.charAt(index);
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
        }
        throw new IllegalStateException("unbalanced CHECK expression starting at offset " + openingIndex);
    }

    private String normalize(String expression) {
        return expression.replace("`", "").replaceAll("\\s+", " ").trim();
    }

    private Path locateRepositoryRoot() {
        Path candidate = Paths.get("").toAbsolutePath();
        for (int depth = 0; depth < 5 && candidate != null; depth++) {
            if (Files.isRegularFile(candidate.resolve("backend/pom.xml"))
                    && Files.isDirectory(candidate.resolve("backend/iam-auth-service"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        return null;
    }
}
