package com.enterprise.iam.authorization.infrastructure.persistence;

import com.enterprise.iam.authorization.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import com.enterprise.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;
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
            Map<String, List<String>> resourceOperations) {
        Integer granted = transactionTemplate.execute(status -> doBootstrap(tenantId, adminRoleId, resourceOperations));
        return granted == null ? 0 : granted;
    }

    private int doBootstrap(
            long tenantId,
            long adminRoleId,
            Map<String, List<String>> resourceOperations) {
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

                if (mapper.countActiveRolePermission(tenantId, adminRoleId, permissionId) == 0) {
                    mapper.insertRolePermission(idGenerator.nextId(), tenantId, adminRoleId, permissionId, now);
                    grantedCount++;
                }
            }
        }

        mapper.upsertTenantPermissionVersion(idGenerator.nextId(), tenantId, "TENANT_BOOTSTRAP");
        return grantedCount;
    }
}
