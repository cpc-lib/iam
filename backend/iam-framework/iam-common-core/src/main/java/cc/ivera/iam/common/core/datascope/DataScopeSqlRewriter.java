package cc.ivera.iam.common.core.datascope;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Appends a WHERE predicate fragment that enforces the resolved data scope.
 * Framework-free: produces SQL text only, never touches connections.
 */
public final class DataScopeSqlRewriter {

    private static final Pattern SAFE_SQL_ALIAS = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,63}$");

    private DataScopeSqlRewriter() {
    }

    /**
     * @param tableAlias optional table alias used for tenant_id/user_id/team_id columns
     * @return a SQL fragment starting with " AND " that can be appended to an
     *         existing WHERE clause (always scoped by tenant_id, DEF-108).
     */
    public static String appendPredicate(DataScopeContext context, String tableAlias) {
        Objects.requireNonNull(context, "context must not be null");
        String prefix = resolvePrefix(tableAlias);
        return switch (context.scope()) {
            case ALL, TENANT -> " AND " + prefix + "tenant_id = " + context.tenantId();
            case TEAM, TEAM_AND_DESCENDANTS -> teamPredicate(context, prefix);
            case SELF -> " AND " + prefix + "tenant_id = " + context.tenantId()
                    + " AND " + prefix + "created_by = " + context.userId();
        };
    }

    private static String resolvePrefix(String tableAlias) {
        if (tableAlias == null || tableAlias.isBlank()) {
            return "";
        }
        String trimmed = tableAlias.trim();
        if (!SAFE_SQL_ALIAS.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid SQL tableAlias: " + tableAlias);
        }
        return trimmed + ".";
    }

    private static String teamPredicate(DataScopeContext context, String prefix) {
        Set<Long> teamIds = context.teamIds();
        if (teamIds.isEmpty()) {
            return " AND 1 = 0";
        }
        String list = teamIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        return " AND " + prefix + "tenant_id = " + context.tenantId()
                + " AND " + prefix + "team_id IN (" + list + ")";
    }
}
