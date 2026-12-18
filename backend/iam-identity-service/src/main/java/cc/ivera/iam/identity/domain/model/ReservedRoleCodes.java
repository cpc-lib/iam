package cc.ivera.iam.identity.domain.model;

import java.util.Locale;
import java.util.Set;

/**
 * Platform-reserved role codes (DEF-167). Only the root tenant may create or bind roles
 * carrying these codes; any other tenant attempting to do so must be rejected so a tenant
 * administrator can never mint a local role that claims platform authority.
 */
public final class ReservedRoleCodes {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    private static final Set<String> RESERVED = Set.of(SUPER_ADMIN);

    private ReservedRoleCodes() {
    }

    public static boolean isReserved(String roleCode) {
        return roleCode != null && RESERVED.contains(roleCode.trim().toUpperCase(Locale.ROOT));
    }
}
