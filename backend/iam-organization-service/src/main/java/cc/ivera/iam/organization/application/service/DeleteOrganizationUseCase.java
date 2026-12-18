package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Soft-deletes an organization/department node after verifying it has no active children or members (DEF-090).
 */
public class DeleteOrganizationUseCase {

    private final OrganizationRepository organizationRepository;
    private final AuditEventRecorder auditEventRecorder;

    public DeleteOrganizationUseCase(OrganizationRepository organizationRepository) {
        this(organizationRepository, null);
    }

    public DeleteOrganizationUseCase(
            OrganizationRepository organizationRepository,
            AuditEventRecorder auditEventRecorder) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository);
        this.auditEventRecorder = auditEventRecorder;
    }

    @Transactional
    public void delete(long tenantId, long organizationId, long expectedVersion) {
        if (tenantId <= 0 || organizationId <= 0) {
            throw new IllegalArgumentException("tenantId and organizationId must be positive");
        }
        organizationRepository.findById(tenantId, organizationId)
                .orElseThrow(() -> new NoSuchElementException("organization not found"));
        if (organizationRepository.countChildren(tenantId, organizationId) > 0) {
            throw new IllegalStateException("IAM_ORG_HAS_CHILDREN: cannot delete organization with child departments");
        }
        if (organizationRepository.countMembers(tenantId, organizationId) > 0) {
            throw new IllegalStateException("IAM_ORG_HAS_MEMBERS: cannot delete organization with active members");
        }
        boolean deleted = organizationRepository.delete(tenantId, organizationId, expectedVersion);
        if (!deleted) {
            throw new IllegalStateException("IAM_ORG_VERSION_CONFLICT: organization version mismatch");
        }
        if (auditEventRecorder != null && tenantId > 0) {
            String mdcUser = org.slf4j.MDC.get("userId");
            long actorId = (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$"))
                    ? Long.parseLong(mdcUser)
                    : 1L;
            java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("expectedVersion", expectedVersion);
            if (mdcUser == null || !mdcUser.matches("^[1-9][0-9]{0,18}$")) {
                detail.put("actorType", "SYSTEM");
            }
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    actorId,
                    "ORGANIZATION_DELETE",
                    "ORGANIZATION",
                    organizationId,
                    detail,
                    null,
                    java.time.Instant.now()));
        }
    }
}
