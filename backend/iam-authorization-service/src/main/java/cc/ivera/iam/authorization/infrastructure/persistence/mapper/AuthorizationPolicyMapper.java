package cc.ivera.iam.authorization.infrastructure.persistence.mapper;

import cc.ivera.iam.authorization.infrastructure.persistence.row.AuthorizationGrantRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.DataScopeListRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.FieldPolicyListRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.MaskStrategyRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.PermissionCatalogRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ResolvedDataScopeRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ResolvedFieldPolicyRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ResourceFieldListRow;
import cc.ivera.iam.authorization.infrastructure.persistence.row.ScopeTeamRow;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

public interface AuthorizationPolicyMapper {

    Long selectTenantPermissionVersion(@Param("tenantId") long tenantId);

    Long selectActiveResourceIdByCode(
            @Param("tenantId") long tenantId,
            @Param("resourceCode") String resourceCode);

    Long selectActiveOperationIdByCode(
            @Param("tenantId") long tenantId,
            @Param("operationCode") String operationCode);

    Boolean selectResourceOperationEnabled(
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId);

    List<AuthorizationGrantRow> selectRoleGrants(
            @Param("tenantId") long tenantId,
            @Param("subjectId") long subjectId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId);

    List<AuthorizationGrantRow> selectTeamRoleGrants(
            @Param("tenantId") long tenantId,
            @Param("subjectId") long subjectId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId);

    int insertDataScope(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("scopeCode") String scopeCode,
            @Param("scopeName") String scopeName,
            @Param("scopeType") String scopeType,
            @Param("customPolicyId") Long customPolicyId,
            @Param("now") Instant now);

    int updateDataScope(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("scopeName") String scopeName,
            @Param("scopeType") String scopeType,
            @Param("customPolicyId") Long customPolicyId,
            @Param("now") Instant now);

    int softDeleteDataScope(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("now") Instant now);

    int insertFieldPolicy(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId,
            @Param("fieldId") long fieldId,
            @Param("readable") boolean readable,
            @Param("writable") boolean writable,
            @Param("hidden") boolean hidden,
            @Param("maskStrategyId") Long maskStrategyId,
            @Param("priority") int priority,
            @Param("now") Instant now);

    int updateFieldPolicy(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("readable") boolean readable,
            @Param("writable") boolean writable,
            @Param("hidden") boolean hidden,
            @Param("maskStrategyId") Long maskStrategyId,
            @Param("priority") int priority,
            @Param("now") Instant now);

    int softDeleteFieldPolicy(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("now") Instant now);

    int upsertTenantPermissionVersion(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("reason") String reason);

    int revokeRolePermissions(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId,
            @Param("now") Instant now);

    int insertRolePermission(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId,
            @Param("permissionId") long permissionId,
            @Param("now") Instant now);

    List<Long> selectActiveRolePermissionIds(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId);

    int revokeTeamRolePermissions(
            @Param("tenantId") long tenantId,
            @Param("teamRoleId") long teamRoleId,
            @Param("now") Instant now);

    Long selectTeamId(
            @Param("tenantId") long tenantId,
            @Param("teamRoleId") long teamRoleId);

    int insertTeamRolePermission(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("teamId") long teamId,
            @Param("teamRoleId") long teamRoleId,
            @Param("permissionId") long permissionId,
            @Param("now") Instant now);

    List<Long> selectActiveTeamRolePermissionIds(
            @Param("tenantId") long tenantId,
            @Param("teamRoleId") long teamRoleId);

    int disableActiveResourceFields(
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("now") Instant now);

    int insertResourceField(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("fieldCode") String fieldCode,
            @Param("propertyPath") String propertyPath,
            @Param("columnName") String columnName,
            @Param("dataType") String dataType,
            @Param("sensitiveLevel") String sensitiveLevel,
            @Param("systemManaged") boolean systemManaged,
            @Param("now") Instant now);

    int deleteRoleDataScopeTeams(
            @Param("tenantId") long tenantId,
            @Param("rolePermissionId") long rolePermissionId);

    int deleteRoleDataScopes(
            @Param("tenantId") long tenantId,
            @Param("rolePermissionId") long rolePermissionId);

    int insertRoleDataScope(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("rolePermissionId") long rolePermissionId,
            @Param("dataScopeId") long dataScopeId,
            @Param("mergeMode") String mergeMode,
            @Param("now") Instant now);

    int insertRoleDataScopeTeam(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("roleDataScopeId") long roleDataScopeId,
            @Param("teamId") long teamId,
            @Param("includeChildren") boolean includeChildren,
            @Param("now") Instant now);

    int deleteRoleFieldPolicies(
            @Param("tenantId") long tenantId,
            @Param("rolePermissionId") long rolePermissionId);

    int insertRoleFieldPolicy(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("rolePermissionId") long rolePermissionId,
            @Param("fieldPolicyId") long fieldPolicyId,
            @Param("now") Instant now);

    List<ResolvedDataScopeRow> selectRoleDataScopes(
            @Param("tenantId") long tenantId,
            @Param("permissionIds") List<Long> permissionIds);

    List<ResolvedDataScopeRow> selectTeamRoleDataScopes(
            @Param("tenantId") long tenantId,
            @Param("permissionIds") List<Long> permissionIds);

    List<ScopeTeamRow> selectRoleDataScopeTeams(
            @Param("tenantId") long tenantId,
            @Param("bindingIds") List<Long> bindingIds);

    List<ScopeTeamRow> selectTeamRoleDataScopeTeams(
            @Param("tenantId") long tenantId,
            @Param("bindingIds") List<Long> bindingIds);

    List<ResolvedFieldPolicyRow> selectRoleFieldPolicies(
            @Param("tenantId") long tenantId,
            @Param("permissionIds") List<Long> permissionIds);

    List<ResolvedFieldPolicyRow> selectTeamRoleFieldPolicies(
            @Param("tenantId") long tenantId,
            @Param("permissionIds") List<Long> permissionIds);

    List<MaskStrategyRow> selectMaskStrategies(
            @Param("tenantId") long tenantId,
            @Param("strategyIds") List<Long> strategyIds);

    Long selectActiveApplicationIdByCode(
            @Param("tenantId") long tenantId,
            @Param("appCode") String appCode);

    int insertApplication(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("appCode") String appCode,
            @Param("appName") String appName,
            @Param("now") Instant now);

    Long selectActiveServiceIdByCode(
            @Param("tenantId") long tenantId,
            @Param("applicationId") long applicationId,
            @Param("serviceCode") String serviceCode);

    int insertService(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("applicationId") long applicationId,
            @Param("serviceCode") String serviceCode,
            @Param("serviceName") String serviceName,
            @Param("now") Instant now);

    int insertResource(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("applicationId") long applicationId,
            @Param("serviceId") long serviceId,
            @Param("resourceCode") String resourceCode,
            @Param("resourceName") String resourceName,
            @Param("resourceType") String resourceType,
            @Param("now") Instant now);

    int insertOperation(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("operationCode") String operationCode,
            @Param("operationName") String operationName,
            @Param("riskLevel") String riskLevel,
            @Param("now") Instant now);

    int insertResourceOperation(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId,
            @Param("now") Instant now);

    Long selectPermissionId(
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId);

    int insertPermission(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId,
            @Param("operationId") long operationId,
            @Param("now") Instant now);

    int countActiveRolePermission(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId,
            @Param("permissionId") long permissionId);

    int revokeRolePermissionsByPermissionId(
            @Param("tenantId") long tenantId,
            @Param("permissionId") long permissionId,
            @Param("now") Instant now);

    List<PermissionCatalogRow> selectPermissionCatalog(@Param("tenantId") long tenantId);

    List<PermissionCatalogRow> selectRolePermissionCatalog(
            @Param("tenantId") long tenantId,
            @Param("roleId") long roleId);

    List<DataScopeListRow> selectDataScopesByTenant(@Param("tenantId") long tenantId);

    List<FieldPolicyListRow> selectFieldPoliciesByTenant(@Param("tenantId") long tenantId);

    List<ResourceFieldListRow> selectResourceFieldsByTenantAndResource(
            @Param("tenantId") long tenantId,
            @Param("resourceId") long resourceId);
}
