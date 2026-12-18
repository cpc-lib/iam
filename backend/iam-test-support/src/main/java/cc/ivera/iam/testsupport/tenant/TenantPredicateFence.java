package cc.ivera.iam.testsupport.tenant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Static gate for tenant isolation in MyBatis XML mappers (DEF-151).
 *
 * <p>The platform does not run a MyBatis {@code TenantLineHandler}: isolation relies on explicit
 * {@code tenant_id} predicates in every statement that touches a tenant-scoped table. A single
 * forgotten predicate would silently open a cross-tenant read/write path (and, once sharding is
 * enabled, broadcast the statement to every shard). This fence turns that silent omission into a
 * build failure.</p>
 *
 * <p>A statement is compliant when its expanded SQL mentions {@code tenant_id}, or when the
 * table it touches is a registered global table, or when the exact
 * {@code mapperFile#statementId} is registered as an owned exception. Exceptions exist for
 * background/platform-wide broadcasts and pre-authentication credential lookups; every entry
 * must name an owner and a reason.</p>
 */
public final class TenantPredicateFence {

    /** Tables without a {@code tenant_id} column by design. */
    private static final Set<String> GLOBAL_TABLES = Set.of(
            "iam_tenant",
            "iam_platform_menu",
            "iam_tenant_package",
            "iam_tenant_package_menu",
            "iam_file_object",
            "iam_menu",
            "iam_permission",
            "iam_ui_schema_metadata",
            "iam_dict_type",
            "iam_dict_data",
            "iam_idempotency_record",
            "iam_outbox",
            "iam_outbox_retry",
            "iam_mq_dead_letter",
            "iam_ui_page_schema",
            "iam_ui_field_schema",
            "iam_job_definition",
            "iam_job_execution_log",
            "iam_wf_definition",
            "iam_wf_definition_version",
            "iam_schema_version",
            "iam_global_person",
            "iam_user_tenant_membership");

    /**
     * Owned exceptions: {@code <mapperFile>#<statementId>} to the reason it is allowed to omit a
     * tenant predicate. Keep this list short, added only with a reviewer-signable justification.
     */
    private static final Map<String, String> EXCEPTIONS = new LinkedHashMap<>();

    private static final String RETENTION_SWEEP =
            "owner=platform-ops: 按时间保留期清理全租户过期行的后台任务，逐租户无意义且会产生 N 次扫描";
    private static final String BACKGROUND_WORKER =
            "owner=platform-ops: 后台 worker 跨租户领取/推进工作项，租户维度由后续行级处理保证";
    private static final String CROSS_TENANT_RECONCILE =
            "owner=file-platform: 物理对象为跨租户内容寻址共享，必须无租户谓词全分片核对引用后才能删除字节";
    private static final String OUTBOX_RELAY =
            "owner=messaging-platform: Outbox/回调中继按全局事件 id 推进发送状态，无对外租户入口";
    private static final String GLOBAL_EVENT_KEY =
            "owner=audit-platform: 幂等反查基于全局唯一键 (source_service, source_event_id)，用于判断同一事件是否已归档";

    static {
        EXCEPTIONS.put("AuthPersistenceMapper.xml#deleteExpiredWebAuthnChallenges", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthPersistenceMapper.xml#deleteExpiredRefreshTokensBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthPersistenceMapper.xml#deleteExpiredLoginSessionsBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthPersistenceMapper.xml#deleteExpiredActiveLoginSessionsBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthPersistenceMapper.xml#deleteTerminalLoginDeliveriesBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthorizationArtifactMapper.xml#deleteExpiredDataPredicateArtifacts", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthorizationArtifactMapper.xml#deleteExpiredFieldReadPlanArtifacts", RETENTION_SWEEP);
        EXCEPTIONS.put("AuthorizationArtifactMapper.xml#deleteExpiredFieldWritePlanArtifacts", RETENTION_SWEEP);
        EXCEPTIONS.put("FilePersistenceMapper.xml#deleteUploadPartsForTerminalSessionsBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("FilePersistenceMapper.xml#deleteTerminalUploadSessionsBefore", RETENTION_SWEEP);
        EXCEPTIONS.put("SharingPersistenceMapper.xml#expireDueShares", RETENTION_SWEEP);
        EXCEPTIONS.put("WorkflowPersistenceMapper.xml#deleteSentOutboxBefore", RETENTION_SWEEP);

        EXCEPTIONS.put("FilePersistenceMapper.xml#findPendingScanIds", BACKGROUND_WORKER);
        EXCEPTIONS.put("FilePersistenceMapper.xml#claimPendingScan", BACKGROUND_WORKER);
        EXCEPTIONS.put("FilePersistenceMapper.xml#requeueStaleScanningFiles", BACKGROUND_WORKER);

        EXCEPTIONS.put("FilePersistenceMapper.xml#countOtherNonPurgedFilesForObject", CROSS_TENANT_RECONCILE);
        EXCEPTIONS.put("FilePersistenceMapper.xml#countNonPurgedFilesForObject", CROSS_TENANT_RECONCILE);
        EXCEPTIONS.put("FilePersistenceMapper.xml#selectOrphanObjects", CROSS_TENANT_RECONCILE);

        EXCEPTIONS.put("WorkflowPersistenceMapper.xml#markOutboxSent", OUTBOX_RELAY);
        EXCEPTIONS.put("WorkflowPersistenceMapper.xml#markOutboxRetryFailed", OUTBOX_RELAY);
        EXCEPTIONS.put("NativeEnginePersistenceMapper.xml#markAfterAddSignConsumed", OUTBOX_RELAY);

        EXCEPTIONS.put("AuditLogPersistenceMapper.xml#selectIdBySourceEvent", GLOBAL_EVENT_KEY);
    }

    private static final Pattern STATEMENT_START = Pattern.compile(
            "<(select|insert|update|delete)\\s+id=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern SQL_FRAGMENT = Pattern.compile(
            "<sql\\s+id=\"([^\"]+)\"[^>]*>(.*?)</sql>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern INCLUDE = Pattern.compile(
            "<include\\s+refid=\"([^\"]+)\"\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TABLE_REFERENCE = Pattern.compile(
            "\\b(?:from|join|update|into)\\s+([A-Za-z_][A-Za-z0-9_]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TENANT_PREDICATE = Pattern.compile("tenant_id", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITIONAL_BLOCK = Pattern.compile(
            "<(if|choose)\\b[^>]*>.*?</\\1>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private TenantPredicateFence() {
    }

    /** Scans every mapper XML below {@code mapperRoot} and returns human-readable violations. */
    public static List<String> violations(Path mapperRoot) {
        List<Path> files;
        try (Stream<Path> stream = Files.walk(mapperRoot)) {
            files = stream.filter(path -> path.toString().endsWith(".xml"))
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to scan mapper directory " + mapperRoot, ex);
        }
        List<String> violations = new ArrayList<>();
        for (Path file : files) {
            violations.addAll(violationsInFile(file));
        }
        return violations;
    }

    private static List<String> violationsInFile(Path file) {
        String xml;
        try {
            xml = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("unable to read mapper " + file, ex);
        }
        Map<String, String> fragments = new LinkedHashMap<>();
        Matcher fragmentMatcher = SQL_FRAGMENT.matcher(xml);
        while (fragmentMatcher.find()) {
            fragments.put(fragmentMatcher.group(1), fragmentMatcher.group(2));
        }

        String fileName = file.getFileName().toString();
        List<String> violations = new ArrayList<>();
        Matcher matcher = STATEMENT_START.matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group(1).toLowerCase();
            String statementId = matcher.group(2);
            int bodyStart = matcher.end();
            int bodyEnd = xml.indexOf("</" + tag + ">", bodyStart);
            if (bodyEnd < 0) {
                violations.add(fileName + "#" + statementId + " -> unclosed <" + tag + ">");
                continue;
            }
            String body = expandIncludes(xml.substring(bodyStart, bodyEnd), fragments);
            Set<String> tenantTables = tenantTables(body);
            if (tenantTables.isEmpty()) {
                continue;
            }
            String unconditionalBody = CONDITIONAL_BLOCK.matcher(body).replaceAll("");
            if (TENANT_PREDICATE.matcher(unconditionalBody).find()) {
                continue;
            }
            Matcher conditionalMatcher = CONDITIONAL_BLOCK.matcher(body);
            boolean optionalPredicate = false;
            while (conditionalMatcher.find()) {
                if (TENANT_PREDICATE.matcher(conditionalMatcher.group()).find()) {
                    violations.add(fileName + "#" + statementId
                            + " -> optional tenant_id predicate inside <if>/<choose>");
                    optionalPredicate = true;
                    break;
                }
            }
            if (optionalPredicate) {
                continue;
            }
            if (EXCEPTIONS.containsKey(fileName + "#" + statementId)) {
                continue;
            }
            violations.add(fileName + "#" + statementId + " -> missing tenant_id predicate for "
                    + tenantTables);
        }
        return violations;
    }

    private static String expandIncludes(String body, Map<String, String> fragments) {
        String expanded = body;
        for (int round = 0; round < 3; round++) {
            Matcher includeMatcher = INCLUDE.matcher(expanded);
            StringBuilder builder = new StringBuilder();
            boolean replaced = false;
            while (includeMatcher.find()) {
                String fragment = fragments.get(includeMatcher.group(1));
                if (fragment == null) {
                    continue;
                }
                includeMatcher.appendReplacement(builder, Matcher.quoteReplacement(fragment));
                replaced = true;
            }
            if (!replaced) {
                return expanded;
            }
            includeMatcher.appendTail(builder);
            expanded = builder.toString();
        }
        return expanded;
    }

    private static Set<String> tenantTables(String sql) {
        Set<String> tables = new LinkedHashSet<>();
        Matcher matcher = TABLE_REFERENCE.matcher(sql);
        while (matcher.find()) {
            String table = matcher.group(1).toLowerCase();
            if (table.startsWith("iam_") && !GLOBAL_TABLES.contains(table)) {
                tables.add(table);
            }
        }
        return tables;
    }

    /** Exposed for documentation: the global tables exempt from tenant predicates. */
    public static Set<String> globalTables() {
        return GLOBAL_TABLES;
    }

    /** Exposed for documentation: currently registered owned exceptions. */
    public static Map<String, String> exceptions() {
        return Map.copyOf(EXCEPTIONS);
    }
}
