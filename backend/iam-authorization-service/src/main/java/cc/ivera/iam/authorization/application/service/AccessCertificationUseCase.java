package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AccessCertificationRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.domain.model.AccessCertificationCampaign;
import cc.ivera.iam.authorization.domain.model.AccessCertificationItem;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * DEF-176 ③: Periodic Access Certification Campaign workflow allowing reviewers to inspect
 * active role-permission grants and either KEEP or REVOKE them with immediate cache invalidation.
 */
public class AccessCertificationUseCase {

    private final AccessCertificationRepository certificationRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public AccessCertificationUseCase(
            AccessCertificationRepository certificationRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.certificationRepository = Objects.requireNonNull(certificationRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public CreateCampaignResult createCampaign(
            long tenantId,
            long actorUserId,
            String campaignName,
            String description,
            Instant dueAt) {
        if (tenantId <= 0 || actorUserId <= 0) {
            throw new IllegalArgumentException("tenantId and actorUserId must be positive");
        }
        if (campaignName == null || campaignName.isBlank()) {
            throw new IllegalArgumentException("campaignName is required");
        }
        Instant now = clock.instant();
        long campaignId = idGenerator.nextId();
        AccessCertificationCampaign campaign = new AccessCertificationCampaign(
                campaignId,
                tenantId,
                campaignName.trim(),
                description == null || description.isBlank() ? null : description.trim(),
                AccessCertificationCampaign.STATUS_OPEN,
                dueAt,
                actorUserId,
                null,
                null,
                0L,
                now,
                now);
        certificationRepository.insertCampaign(campaign);
        int snapshottedItems = certificationRepository.snapshotActiveRolePermissionsToCampaign(
                tenantId, campaignId, now);

        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorUserId,
                "CREATE_CERTIFICATION_CAMPAIGN",
                "ACCESS_CERTIFICATION",
                campaignId,
                Map.of("campaignName", campaign.campaignName(), "itemCount", snapshottedItems),
                null,
                now));
        return new CreateCampaignResult(campaign, snapshottedItems);
    }

    public List<AccessCertificationCampaign> listCampaigns(long tenantId) {
        return certificationRepository.listCampaigns(tenantId);
    }

    public List<AccessCertificationItem> listItems(long tenantId, long campaignId) {
        certificationRepository.findCampaignById(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("certification campaign not found: " + campaignId));
        return certificationRepository.listItems(tenantId, campaignId);
    }

    public AccessCertificationItem decideItem(
            long tenantId,
            long campaignId,
            long itemId,
            long reviewerId,
            String rawDecision,
            String reviewComment) {
        var campaign = certificationRepository.findCampaignById(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("certification campaign not found: " + campaignId));
        if (!campaign.isOpen()) {
            throw new IllegalStateException("certification campaign is already closed");
        }
        String decision = rawDecision == null ? "" : rawDecision.trim().toUpperCase();
        if (!AccessCertificationItem.DECISION_KEEP.equals(decision)
                && !AccessCertificationItem.DECISION_REVOKE.equals(decision)) {
            throw new IllegalArgumentException("decision must be KEEP or REVOKE");
        }
        var item = certificationRepository.findItemById(tenantId, campaignId, itemId)
                .orElseThrow(() -> new IllegalArgumentException("certification item not found: " + itemId));

        Instant now = clock.instant();
        String comment = reviewComment == null ? "" : reviewComment.trim();
        boolean updated = certificationRepository.recordItemDecision(
                tenantId, campaignId, itemId, decision, reviewerId, comment, item.version(), now);
        if (!updated) {
            throw new IllegalStateException("certification item version conflict");
        }

        if (AccessCertificationItem.DECISION_REVOKE.equals(decision)) {
            int revoked = certificationRepository.revokeSingleRolePermission(
                    tenantId, item.roleId(), item.permissionId(), now);
            if (revoked > 0) {
                permissionVersionRepository.incrementTenantPermissionVersion(
                        tenantId, "ACCESS_CERTIFICATION_REVOKE:" + campaignId + ":" + itemId);
                if (planCache != null) {
                    planCache.evictTenant(tenantId);
                }
            }
        }

        auditEventRecorder.record(new AuditEvent(
                tenantId,
                reviewerId,
                "CERTIFICATION_" + decision,
                "ACCESS_CERTIFICATION_ITEM",
                itemId,
                Map.of(
                        "campaignId", campaignId,
                        "campaignScope", "ROLE_PERMISSION_TEMPLATE",
                        "roleId", item.roleId(),
                        "permission", item.resourceCode() + ":" + item.operationCode(),
                        "comment", comment),
                null,
                now));

        return new AccessCertificationItem(
                item.id(), item.tenantId(), item.campaignId(), item.roleId(), item.permissionId(),
                item.resourceCode(), item.operationCode(), decision, reviewerId, comment,
                now, item.version() + 1, item.createdAt(), now);
    }

    public AccessCertificationCampaign closeCampaign(long tenantId, long campaignId, long actorUserId) {
        var campaign = certificationRepository.findCampaignById(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("certification campaign not found: " + campaignId));
        if (!campaign.isOpen()) {
            return campaign;
        }
        Instant now = clock.instant();
        boolean closed = certificationRepository.closeCampaign(
                tenantId, campaignId, actorUserId, campaign.version(), now);
        if (!closed) {
            throw new IllegalStateException("certification campaign close version conflict");
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorUserId,
                "CLOSE_CERTIFICATION_CAMPAIGN",
                "ACCESS_CERTIFICATION",
                campaignId,
                Map.of("campaignName", campaign.campaignName()),
                null,
                now));
        return new AccessCertificationCampaign(
                campaign.id(), campaign.tenantId(), campaign.campaignName(), campaign.description(),
                AccessCertificationCampaign.STATUS_CLOSED, campaign.dueAt(), campaign.createdBy(),
                actorUserId, now, campaign.version() + 1, campaign.createdAt(), now);
    }

    public record CreateCampaignResult(AccessCertificationCampaign campaign, int itemCount) {
    }
}
