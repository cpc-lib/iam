package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * JDBC/MyBatis-XML implementation of {@link TenantPermissionBootstrapRepository} (DEF-061).
 */
public final class JdbcTenantPermissionBootstrapRepository implements TenantPermissionBootstrapRepository {

    private static final String DEFAULT_APP_CODE = "iam-platform";
    private static final String DEFAULT_SERVICE_CODE = "iam-core";

    private final AuthorizationPolicyMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public JdbcTenantPermissionBootstrapRepository(
            AuthorizationPolicyMapper mapper,
            PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper);
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public int bootstrapAdminPermissions(
            long tenantId,
            long adminRoleId,
            Map<String, List<String>> resourceOperations,
            Map<String, List<String>> defaultGrantedOperations) {
        Integer granted = transactionTemplate.execute(
                status -> doBootstrap(tenantId, adminRoleId, resourceOperations, defaultGrantedOperations));
        return granted == null ? 0 : granted;
    }

    private int doBootstrap(
            long tenantId,
            long adminRoleId,
            Map<String, List<String>> resourceOperations,
            Map<String, List<String>> defaultGrantedOperations) {
        Instant now = clock.instant();

        Long applicationId = mapper.selectActiveApplicationIdByCode(tenantId, DEFAULT_APP_CODE);
        if (applicationId == null) {
            applicationId = idGenerator.nextId();
            mapper.insertApplication(applicationId, tenantId, DEFAULT_APP_CODE, "IAM Platform", now);
        }

        Long serviceId = mapper.selectActiveServiceIdByCode(tenantId, applicationId, DEFAULT_SERVICE_CODE);
        if (serviceId == null) {
            serviceId = idGenerator.nextId();
            mapper.insertService(serviceId, tenantId, applicationId, DEFAULT_SERVICE_CODE, "IAM Core Services", now);
        }

        Map<String, Long> operationCache = new HashMap<>();
        int grantedCount = 0;

        for (Map.Entry<String, List<String>> entry : resourceOperations.entrySet()) {
            String resourceCode = entry.getKey();
            Long resourceId = mapper.selectActiveResourceIdByCode(tenantId, resourceCode);
            if (resourceId == null) {
                resourceId = idGenerator.nextId();
                mapper.insertResource(
                        resourceId, tenantId, applicationId, serviceId,
                        resourceCode, resourceCode, "BUSINESS", now);
            }

            for (String operationCode : entry.getValue()) {
                Long operationId = operationCache.get(operationCode);
                if (operationId == null) {
                    operationId = mapper.selectActiveOperationIdByCode(tenantId, operationCode);
                    if (operationId == null) {
                        operationId = idGenerator.nextId();
                        mapper.insertOperation(operationId, tenantId, operationCode, operationCode, "MEDIUM", now);
                    }
                    operationCache.put(operationCode, operationId);
                }

                if (mapper.selectResourceOperationEnabled(tenantId, resourceId, operationId) == null) {
                    mapper.insertResourceOperation(idGenerator.nextId(), tenantId, resourceId, operationId, now);
                }

                Long permissionId = mapper.selectPermissionId(tenantId, resourceId, operationId);
                if (permissionId == null) {
                    permissionId = idGenerator.nextId();
                    mapper.insertPermission(permissionId, tenantId, resourceId, operationId, now);
                }

                if (!defaultGrantedOperations.getOrDefault(resourceCode, List.of()).contains(operationCode)) {
                    continue;
                }
                if (mapper.countActiveRolePermission(tenantId, adminRoleId, permissionId) == 0) {
                    mapper.insertRolePermission(idGenerator.nextId(), tenantId, adminRoleId, permissionId, now);
                    grantedCount++;
                }
            }
        }

        mapper.upsertTenantPermissionVersion(idGenerator.nextId(), tenantId, "TENANT_BOOTSTRAP");
        return grantedCount;
    }

    @Override
    public int pruneRevokedPermissionCodes(
            long tenantId,
            List<String> revokedPermissionCodes,
            String reason) {
        if (revokedPermissionCodes == null || revokedPermissionCodes.isEmpty()) {
            return 0;
        }
        Integer revoked = transactionTemplate.execute(
                status -> doPruneRevokedPermissionCodes(tenantId, revokedPermissionCodes, reason));
        return revoked == null ? 0 : revoked;
    }

    private int doPruneRevokedPermissionCodes(
            long tenantId,
            List<String> revokedPermissionCodes,
            String reason) {
        Instant now = clock.instant();
        int totalRevoked = 0;
        for (String code : revokedPermissionCodes) {
            if (code == null || code.isBlank()) {
                continue;
            }
            int sep = code.indexOf(':');
            if (sep <= 0 || sep >= code.length() - 1) {
                continue;
            }
            String resourceCode = code.substring(0, sep).trim();
            String operationCode = code.substring(sep + 1).trim();
            Long resourceId = mapper.selectActiveResourceIdByCode(tenantId, resourceCode);
            if (resourceId == null) {
                continue;
            }
            Long operationId = mapper.selectActiveOperationIdByCode(tenantId, operationCode);
            if (operationId == null) {
                continue;
            }
            Long permissionId = mapper.selectPermissionId(tenantId, resourceId, operationId);
            if (permissionId == null) {
                continue;
            }
            totalRevoked += mapper.revokeRolePermissionsByPermissionId(tenantId, permissionId, now);
        }
        if (totalRevoked > 0) {
            String normalizedReason = (reason == null || reason.isBlank())
                    ? "PLATFORM_ENTITLEMENT_PRUNE"
                    : reason.trim();
            mapper.upsertTenantPermissionVersion(idGenerator.nextId(), tenantId, normalizedReason);
        }
        return totalRevoked;
    }

    @Override
    public int registerCatalogEntries(
            long tenantId,
            Map<String, List<String>> resourceOperations) {
        if (resourceOperations == null || resourceOperations.isEmpty()) {
            return 0;
        }
        Integer created = transactionTemplate.execute(status -> doRegisterCatalog(tenantId, resourceOperations));
        return created == null ? 0 : created;
    }

    private int doRegisterCatalog(long tenantId, Map<String, List<String>> resourceOperations) {
        Instant now = clock.instant();
        Long applicationId = mapper.selectActiveApplicationIdByCode(tenantId, DEFAULT_APP_CODE);
        if (applicationId == null) {
            applicationId = idGenerator.nextId();
            mapper.insertApplication(applicationId, tenantId, DEFAULT_APP_CODE, "IAM Platform", now);
        }
        Long serviceId = mapper.selectActiveServiceIdByCode(tenantId, applicationId, DEFAULT_SERVICE_CODE);
        if (serviceId == null) {
            serviceId = idGenerator.nextId();
            mapper.insertService(serviceId, tenantId, applicationId, DEFAULT_SERVICE_CODE, "IAM Core Services", now);
        }
        Map<String, Long> operationCache = new HashMap<>();
        int newlyCreated = 0;
        for (Map.Entry<String, List<String>> entry : resourceOperations.entrySet()) {
            String resourceCode = entry.getKey() == null ? "" : entry.getKey().trim();
            if (resourceCode.isEmpty() || entry.getValue() == null) {
                continue;
            }
            Long resourceId = mapper.selectActiveResourceIdByCode(tenantId, resourceCode);
            if (resourceId == null) {
                resourceId = idGenerator.nextId();
                mapper.insertResource(
                        resourceId, tenantId, applicationId, serviceId,
                        resourceCode, resourceCode, "BUSINESS", now);
            }
            for (String rawOp : entry.getValue()) {
                String opCode = rawOp == null ? "" : rawOp.trim();
                if (opCode.isEmpty()) {
                    continue;
                }
                Long operationId = operationCache.get(opCode);
                if (operationId == null) {
                    operationId = mapper.selectActiveOperationIdByCode(tenantId, opCode);
                    if (operationId == null) {
                        operationId = idGenerator.nextId();
                        mapper.insertOperation(operationId, tenantId, opCode, opCode, "MEDIUM", now);
                    }
                    operationCache.put(opCode, operationId);
                }
                if (mapper.selectResourceOperationEnabled(tenantId, resourceId, operationId) == null) {
                    mapper.insertResourceOperation(idGenerator.nextId(), tenantId, resourceId, operationId, now);
                }
                if (mapper.selectPermissionId(tenantId, resourceId, operationId) == null) {
                    mapper.insertPermission(idGenerator.nextId(), tenantId, resourceId, operationId, now);
                    newlyCreated++;
                }
            }
        }
        return newlyCreated;
    }
}
