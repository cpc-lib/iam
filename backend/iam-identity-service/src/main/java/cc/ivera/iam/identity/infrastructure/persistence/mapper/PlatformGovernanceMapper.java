package cc.ivera.iam.identity.infrastructure.persistence.mapper;

import cc.ivera.iam.identity.infrastructure.persistence.row.PlatformMenuRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantEntitlementMetaRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantMenuEntitlementRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantOffboardingJobRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantPackageRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantPolicyRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantQuotaRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.UserInvitationRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface PlatformGovernanceMapper {

    // --- iam_platform_menu (global table) ---

    List<PlatformMenuRow> selectPlatformMenus(
            @Param("menuScope") String menuScope,
            @Param("status") String status);

    PlatformMenuRow selectPlatformMenuById(@Param("id") long id);

    PlatformMenuRow selectPlatformMenuByKey(@Param("menuKey") String menuKey);

    int insertPlatformMenu(
            @Param("id") long id,
            @Param("parentId") Long parentId,
            @Param("menuKey") String menuKey,
            @Param("menuType") String menuType,
            @Param("menuScope") String menuScope,
            @Param("title") String title,
            @Param("path") String path,
            @Param("component") String component,
            @Param("icon") String icon,
            @Param("sortOrder") int sortOrder,
            @Param("permissionCode") String permissionCode,
            @Param("permissionCodesJson") String permissionCodesJson,
            @Param("status") String status,
            @Param("visible") boolean visible,
            @Param("now") Instant now);

    int updatePlatformMenu(
            @Param("id") long id,
            @Param("parentId") Long parentId,
            @Param("title") String title,
            @Param("path") String path,
            @Param("component") String component,
            @Param("icon") String icon,
            @Param("sortOrder") int sortOrder,
            @Param("permissionCode") String permissionCode,
            @Param("permissionCodesJson") String permissionCodesJson,
            @Param("status") String status,
            @Param("visible") boolean visible,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    // --- iam_tenant_package & iam_tenant_package_menu (global tables) ---

    List<TenantPackageRow> selectAllTenantPackages();

    TenantPackageRow selectTenantPackageById(@Param("packageId") long packageId);

    TenantPackageRow selectTenantPackageByCode(@Param("packageCode") String packageCode);

    List<Long> selectPackageMenuIds(@Param("packageId") long packageId);

    long countBoundActiveTenantsByPackageId(@Param("packageId") long packageId);

    List<Long> selectBoundActiveTenantIdsByPackageId(@Param("packageId") long packageId);

    int insertTenantPackage(
            @Param("id") long id,
            @Param("packageCode") String packageCode,
            @Param("packageName") String packageName,
            @Param("description") String description,
            @Param("defaultMaxUsers") int defaultMaxUsers,
            @Param("defaultMaxStorageBytes") long defaultMaxStorageBytes,
            @Param("status") String status,
            @Param("now") Instant now);

    int updateTenantPackage(
            @Param("id") long id,
            @Param("packageName") String packageName,
            @Param("description") String description,
            @Param("defaultMaxUsers") int defaultMaxUsers,
            @Param("defaultMaxStorageBytes") long defaultMaxStorageBytes,
            @Param("status") String status,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int deletePackageMenusByPackageId(@Param("packageId") long packageId);

    int insertPackageMenu(
            @Param("id") long id,
            @Param("packageId") long packageId,
            @Param("platformMenuId") long platformMenuId,
            @Param("now") Instant now);

    // --- iam_tenant entitlement metadata (global table) ---

    TenantEntitlementMetaRow selectTenantEntitlementMeta(@Param("tenantId") long tenantId);

    int updateTenantEntitlementMeta(
            @Param("tenantId") long tenantId,
            @Param("packageId") Long packageId,
            @Param("entitlementMode") String entitlementMode,
            @Param("expectedEntitlementVersion") long expectedEntitlementVersion,
            @Param("now") Instant now);

    // --- iam_tenant_menu_entitlement & tenant-scoped iam_menu / iam_role_menu (sharded by tenant_id) ---

    List<TenantMenuEntitlementRow> selectTenantEntitlements(@Param("tenantId") long tenantId);

    int deleteTenantEntitlements(@Param("tenantId") long tenantId);

    int insertTenantEntitlement(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("platformMenuId") long platformMenuId,
            @Param("menuKey") String menuKey,
            @Param("sourceType") String sourceType,
            @Param("grantedBy") long grantedBy,
            @Param("grantedAt") Instant grantedAt,
            @Param("version") long version);

    int disableUnentitledPlatformSyncedMenus(
            @Param("tenantId") long tenantId,
            @Param("entitledMenuKeys") List<String> entitledMenuKeys,
            @Param("now") Instant now);

    int disableAllPlatformSyncedMenus(
            @Param("tenantId") long tenantId,
            @Param("now") Instant now);

    Long selectTenantMenuIdByKey(
            @Param("tenantId") long tenantId,
            @Param("menuKey") String menuKey);

    int upsertProjectedTenantMenu(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("platformMenuId") long platformMenuId,
            @Param("parentId") Long parentId,
            @Param("menuKey") String menuKey,
            @Param("title") String title,
            @Param("path") String path,
            @Param("component") String component,
            @Param("icon") String icon,
            @Param("sortOrder") int sortOrder,
            @Param("permissionCode") String permissionCode,
            @Param("visible") boolean visible,
            @Param("now") Instant now);

    int pruneRevokedRoleMenusByTenant(
            @Param("tenantId") long tenantId,
            @Param("entitledMenuIds") List<Long> entitledMenuIds);

    int deleteAllRoleMenusByTenant(@Param("tenantId") long tenantId);

    Long selectTenantAdminRoleId(@Param("tenantId") long tenantId);

    int deleteRoleMenusByRole(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId);

    int insertRoleMenu(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId,
            @Param("menuId") long menuId,
            @Param("now") Instant now);

    List<Long> selectTenantAdminAssignedPlatformMenuIds(@Param("tenantId") long tenantId);

    List<Long> selectEntitledTenantMenuIds(@Param("tenantId") long tenantId);

    // --- DEF-172: iam_tenant_policy & iam_tenant_quota (global ds0, keyed by tenant_id) ---

    TenantPolicyRow selectTenantPolicy(@Param("tenantId") long tenantId);

    int upsertTenantPolicy(
            @Param("tenantId") long tenantId,
            @Param("minPasswordLength") int minPasswordLength,
            @Param("requirePasswordComplexity") boolean requirePasswordComplexity,
            @Param("maxLoginFailures") int maxLoginFailures,
            @Param("lockoutMinutes") int lockoutMinutes,
            @Param("sessionTtlMinutes") int sessionTtlMinutes,
            @Param("mfaRequired") boolean mfaRequired,
            @Param("allowedIpCidrs") String allowedIpCidrs,
            @Param("brandName") String brandName,
            @Param("brandLogoUrl") String brandLogoUrl,
            @Param("now") Instant now);

    TenantQuotaRow selectTenantQuota(@Param("tenantId") long tenantId);

    int upsertTenantQuota(
            @Param("tenantId") long tenantId,
            @Param("maxUsers") int maxUsers,
            @Param("maxRoles") int maxRoles,
            @Param("maxStorageBytes") long maxStorageBytes,
            @Param("rateLimitRps") int rateLimitRps,
            @Param("now") Instant now);

    long countActiveUsersByTenant(@Param("tenantId") long tenantId);

    long countActiveRolesByTenant(@Param("tenantId") long tenantId);

    // --- DEF-172 ③: iam_tenant_offboarding_job (global ds0, keyed by tenant_id) ---

    TenantOffboardingJobRow selectLatestOffboardingJob(@Param("tenantId") long tenantId);

    int insertOffboardingJob(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("status") String status,
            @Param("reason") String reason,
            @Param("coolingDays") int coolingDays,
            @Param("coolingEndsAt") Instant coolingEndsAt,
            @Param("exportSnapshotJson") String exportSnapshotJson,
            @Param("requestedBy") long requestedBy,
            @Param("now") Instant now);

    int markOffboardingCancelled(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int markOffboardingErased(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("erasedBy") long erasedBy,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int softDeleteTenantForErasure(
            @Param("tenantId") long tenantId,
            @Param("now") Instant now);

    int cascadeDisableUsersForErasure(
            @Param("tenantId") long tenantId,
            @Param("now") Instant now);

    int cascadeDisableRolesForErasure(
            @Param("tenantId") long tenantId,
            @Param("now") Instant now);

    // --- DEF-173 ④: iam_user_invitation (tenant-scoped sharded table) ---

    int revokePendingInvitationsByUser(
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("now") Instant now);

    int insertUserInvitation(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("userId") long userId,
            @Param("tokenHash") String tokenHash,
            @Param("status") String status,
            @Param("expiresAt") Instant expiresAt,
            @Param("createdBy") long createdBy,
            @Param("now") Instant now);

    UserInvitationRow selectUserInvitationByTokenHash(
            @Param("tenantId") long tenantId,
            @Param("tokenHash") String tokenHash);

    int markUserInvitationAccepted(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("expectedVersion") long expectedVersion,
            @Param("acceptedAt") Instant acceptedAt);
}
