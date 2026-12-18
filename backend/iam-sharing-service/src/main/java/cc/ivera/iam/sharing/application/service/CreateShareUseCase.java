package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.sharing.application.command.CreateShareCommand;
import cc.ivera.iam.sharing.application.exception.ShareDomainInvariantException;
import cc.ivera.iam.sharing.application.model.CreateShareResult;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.sharing.application.port.out.ShareAclEventAppender;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareProjectionEpochStore;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareAcl;
import cc.ivera.iam.sharing.domain.model.ShareAclStatus;
import cc.ivera.iam.sharing.domain.model.ShareScopeType;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class CreateShareUseCase {

    private final ShareRepository shareRepository;
    private final ShareAclRepository shareAclRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final ShareAclEventAppender eventAppender;
    private final ShareProjectionEpochStore epochStore;
    private final AuditEventRecorder auditEventRecorder;

    public CreateShareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            ShareAclEventAppender eventAppender,
            ShareProjectionEpochStore epochStore,
            AuditEventRecorder auditEventRecorder) {
        this.shareRepository = Objects.requireNonNull(shareRepository);
        this.shareAclRepository = Objects.requireNonNull(shareAclRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.eventAppender = eventAppender;
        this.epochStore = epochStore;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateShareResult create(CreateShareCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        Instant now = clock.instant();
        if (!command.expireAt().isAfter(now)) {
            throw new ShareDomainInvariantException("expireAt must be in the future");
        }
        if (new HashSet<>(command.operationIds()).size() != command.operationIds().size()) {
            throw new ShareDomainInvariantException("operationIds must be unique");
        }
        if (command.scopeType() == ShareScopeType.FOLDER_INHERITED) {
            if (command.folderPath() == null || command.folderPath().isBlank()) {
                throw new ShareDomainInvariantException("folderPath is required for FOLDER_INHERITED share");
            }
            String fp = command.folderPath().trim();
            if (fp.contains("..") || fp.contains("\\") || fp.indexOf('\0') >= 0) {
                throw new ShareDomainInvariantException("folderPath must not contain path traversal or control characters");
            }
        }
        if (command.scopeType() == ShareScopeType.COLLECTION
                && (command.collectionResourceIds() == null || command.collectionResourceIds().isEmpty())) {
            throw new ShareDomainInvariantException("collectionResourceIds is required for COLLECTION share");
        }
        Map<Long, List<ShareAcl.ShareFieldPermission>> fieldsByOperation =
                resolveFieldGrants(command.fields(), new HashSet<>(command.operationIds()));

        long shareId = idGenerator.nextId();
        long rootShareId = shareId;
        int shareDepth = 0;
        if (command.parentShareId() != null) {
            Share parent = shareRepository.findById(command.tenantId(), command.parentShareId())
                    .orElseThrow(() -> new ShareDomainInvariantException("parent share not found"));
            rootShareId = parent.rootShareId();
            shareDepth = parent.shareDepth() + 1;
            if (shareDepth > 8) {
                throw new ShareDomainInvariantException("maximum share depth (8) exceeded");
            }
        }

        Share share = new Share(
                shareId,
                command.tenantId(),
                command.resourceId(),
                command.resourceInstanceKey(),
                command.targetType(),
                command.targetId(),
                command.creatorUserId(),
                command.parentShareId(),
                rootShareId,
                shareDepth,
                ShareStatus.ACTIVE,
                now,
                command.expireAt(),
                command.canReshare(),
                1,
                null,
                null,
                null,
                0,
                now,
                now,
                command.scopeType(),
                command.folderPath(),
                command.collectionResourceIds());
        shareRepository.save(share);

        List<ShareAcl> acls = new ArrayList<>();
        for (Long operationId : command.operationIds()) {
            long aclId = idGenerator.nextId();
            acls.add(new ShareAcl(
                    aclId,
                    command.tenantId(),
                    shareId,
                    operationId,
                    ShareAclStatus.ACTIVE,
                    0,
                    now,
                    fieldsByOperation.getOrDefault(operationId, List.of())));
        }
        shareAclRepository.saveAll(acls);

        if (eventAppender != null) {
            long epoch = epochStore != null
                    ? epochStore.nextEpoch(command.tenantId(), command.resourceId())
                    : 1L;
            eventAppender.appendGranted(share, acls, epoch, now);
        }

        auditEventRecorder.record(new AuditEvent(
                command.tenantId(),
                command.creatorUserId(),
                "GRANT",
                "SHARE",
                shareId,
                Map.of(
                        "resourceId", command.resourceId(),
                        "targetType", command.targetType().name(),
                        "targetId", command.targetId()),
                null,
                null));

        return new CreateShareResult(
                shareId,
                ShareStatus.ACTIVE,
                0,
                share.scopeType(),
                share.folderPath(),
                share.collectionResourceIds());
    }

    /**
     * Validates the request field grants and groups them by operation.
     * Field grants are persisted and carried in the share ACL event
     * for authorization-service projection and runtime enforcement.
     */
    static Map<Long, List<ShareAcl.ShareFieldPermission>> resolveFieldGrants(
            List<CreateShareCommand.FieldGrant> fields, Set<Long> operationIds) {
        Map<Long, List<ShareAcl.ShareFieldPermission>> byOperation = new LinkedHashMap<>();
        Set<String> uniqueGrants = new HashSet<>();
        for (CreateShareCommand.FieldGrant grant : fields) {
            if (!operationIds.contains(grant.operationId())) {
                throw new ShareDomainInvariantException(
                        "field grant operationId must be one of the share operations");
            }
            if (grant.hidden() && (grant.readable() || grant.writable())) {
                throw new ShareDomainInvariantException(
                        "hidden field grant cannot be readable or writable");
            }
            String uniquenessKey = grant.operationId() + ":" + grant.fieldId();
            if (!uniqueGrants.add(uniquenessKey)) {
                throw new ShareDomainInvariantException(
                        "duplicate field grant for operationId and fieldId");
            }
            byOperation.computeIfAbsent(grant.operationId(), ignored -> new ArrayList<>())
                    .add(new ShareAcl.ShareFieldPermission(
                            grant.fieldId(),
                            grant.readable(),
                            grant.writable(),
                            grant.hidden(),
                            grant.maskStrategyId()));
        }
        return byOperation;
    }
}
