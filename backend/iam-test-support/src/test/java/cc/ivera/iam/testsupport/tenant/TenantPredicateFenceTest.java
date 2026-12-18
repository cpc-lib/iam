package cc.ivera.iam.testsupport.tenant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Enforces DEF-151: every MyBatis statement touching a tenant-scoped table must carry an
 * explicit {@code tenant_id} predicate (or be a registered global table / owned exception).
 *
 * <p>Failing this test means a new or edited mapper can read or write across tenants.</p>
 */
class TenantPredicateFenceTest {

    @Test
    void everyTenantTableStatementCarriesTenantPredicate() throws IOException {
        List<Path> mapperRoots = mapperRoots();
        assertThat(mapperRoots)
                .as("no mapper directories discovered; the fence would silently pass")
                .isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path root : mapperRoots) {
            violations.addAll(TenantPredicateFence.violations(root));
        }

        assertThat(violations)
                .as("tenant tables accessed without a tenant_id predicate. Add the predicate, or "
                        + "register the statement in TenantPredicateFence.EXCEPTIONS with an owner "
                        + "and reason (DEF-151).")
                .isEmpty();
    }

    private static List<Path> mapperRoots() throws IOException {
        Path backendRoot = Path.of("").toAbsolutePath().getParent();
        try (Stream<Path> stream = Files.list(backendRoot)) {
            return stream.filter(Files::isDirectory)
                    .map(module -> module.resolve("src/main/resources/mapper"))
                    .filter(Files::isDirectory)
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    @Test
    void fenceFailsWhenTenantPredicateIsMissing(@TempDir Path tempDir) throws IOException {
        write(tempDir, "SampleMapper.xml", """
                <mapper namespace="sample">
                    <select id="findWithoutPredicate">
                        SELECT id, file_name FROM iam_file WHERE id = #{fileId}
                    </select>
                    <select id="findWithPredicate">
                        SELECT id, file_name FROM iam_file
                        WHERE tenant_id = #{tenantId} AND id = #{fileId}
                    </select>
                    <select id="findGlobalTable">
                        SELECT id FROM iam_file_object WHERE id = #{objectId}
                    </select>
                </mapper>
                """);

        assertThat(TenantPredicateFence.violations(tempDir))
                .containsExactly("SampleMapper.xml#findWithoutPredicate -> missing tenant_id predicate "
                        + "for [iam_file]");
    }

    @Test
    void fenceExpandsSqlIncludesBeforeChecking(@TempDir Path tempDir) throws IOException {
        write(tempDir, "IncludeMapper.xml", """
                <mapper namespace="sample">
                    <sql id="tenantScope">tenant_id = #{tenantId}</sql>
                    <update id="touch">
                        UPDATE iam_user SET updated_at = #{now}
                        WHERE id = #{userId} AND <include refid="tenantScope"/>
                    </update>
                </mapper>
                """);

        assertThat(TenantPredicateFence.violations(tempDir)).isEmpty();
    }

    @Test
    void fenceRejectsOptionalTenantPredicate(@TempDir Path tempDir) throws IOException {
        write(tempDir, "OptionalMapper.xml", """
                <mapper namespace="sample">
                    <select id="findWithOptionalPredicate">
                        SELECT id FROM iam_file
                        WHERE id = #{fileId}
                        <if test="tenantId != null and tenantId > 0">
                            AND tenant_id = #{tenantId}
                        </if>
                    </select>
                    <select id="findWithChoosePredicate">
                        SELECT id FROM iam_file
                        <where>
                            <choose>
                                <when test="tenantId != null">tenant_id = #{tenantId}</when>
                            </choose>
                        </where>
                    </select>
                </mapper>
                """);

        assertThat(TenantPredicateFence.violations(tempDir))
                .containsExactly(
                        "OptionalMapper.xml#findWithOptionalPredicate -> optional tenant_id predicate inside <if>/<choose>",
                        "OptionalMapper.xml#findWithChoosePredicate -> optional tenant_id predicate inside <if>/<choose>");
    }

    private static void write(Path dir, String name, String content) throws IOException {
        Files.writeString(dir.resolve(name), content);
    }
}
