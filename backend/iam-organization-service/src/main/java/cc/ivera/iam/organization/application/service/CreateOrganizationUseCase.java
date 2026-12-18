package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.organization.application.command.CreateOrganizationCommand;
import cc.ivera.iam.organization.application.model.CreateOrganizationResult;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class CreateOrganizationUseCase {

    private final OrganizationRepository organizationRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public CreateOrganizationUseCase(
            OrganizationRepository organizationRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(organizationRepository, idGenerator, clock, null);
    }

    public CreateOrganizationUseCase(
            OrganizationRepository organizationRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
    }

    @Transactional
    public CreateOrganizationResult create(CreateOrganizationCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (organizationRepository.findByCode(command.tenantId(), command.orgCode()).isPresent()) {
            throw new IllegalStateException("organization code already exists");
        }

        Instant now = clock.instant();
        long organizationId = idGenerator.nextId();

        int depth;
        String materializedPath;
        if (command.parentId() == null) {
            depth = 0;
            materializedPath = "/" + organizationId + "/";
        } else {
            Organization parent = organizationRepository.findById(command.tenantId(), command.parentId())
                    .orElseThrow(() -> new IllegalArgumentException("parent organization not found"));
            if (parent.status() != OrganizationStatus.ACTIVE) {
                throw new IllegalStateException("parent organization is not active");
            }
            depth = parent.depth() + 1;
            materializedPath = parent.materializedPath() + organizationId + "/";
        }

        Organization organization = new Organization(
                organizationId,
                command.tenantId(),
                command.orgCode(),
                command.orgName(),
                command.parentId(),
                command.leaderUserId(),
                materializedPath,
                depth,
                OrganizationStatus.ACTIVE,
                0,
                now,
                now);
        organizationRepository.save(organization);
        if (auditEventRecorder != null && command.tenantId() > 0) {
            String mdcUser = org.slf4j.MDC.get("userId");
            long actorId = (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$"))
                    ? Long.parseLong(mdcUser)
                    : 1L;
            java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("orgCode", command.orgCode());
            detail.put("orgName", command.orgName());
            if (mdcUser == null || !mdcUser.matches("^[1-9][0-9]{0,18}$")) {
                detail.put("actorType", "SYSTEM");
            }
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    actorId,
                    "ORGANIZATION_CREATE",
                    "ORGANIZATION",
                    organizationId,
                    detail,
                    null,
                    now));
        }
        return new CreateOrganizationResult(organizationId, OrganizationStatus.ACTIVE, 0);
    }
}
