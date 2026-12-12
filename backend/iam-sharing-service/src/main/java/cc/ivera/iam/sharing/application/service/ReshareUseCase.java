package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.sharing.application.command.CreateShareCommand;
import cc.ivera.iam.sharing.application.command.ReshareCommand;
import cc.ivera.iam.sharing.application.model.CreateShareResult;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareAcl;
import cc.ivera.iam.sharing.domain.model.ShareScopeType;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import cc.ivera.iam.sharing.domain.model.ShareTargetType;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class ReshareUseCase {

    private static final int MAX_SHARE_DEPTH = 8;

    private final ShareRepository shareRepository;
    private final ShareAclRepository shareAclRepository;
    private final CreateShareUseCase createShareUseCase;
    private final Clock clock;

    public ReshareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            CreateShareUseCase createShareUseCase,
            Clock clock) {
        this.shareRepository = Objects.requireNonNull(shareRepository);
        this.shareAclRepository = Objects.requireNonNull(shareAclRepository);
        this.createShareUseCase = Objects.requireNonNull(createShareUseCase);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateShareResult reshare(ReshareCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        CreateShareCommand createCommand = command.command();
        long parentShareId = createCommand.parentShareId();

        // Lock parent row FOR UPDATE to prevent TOCTOU race against concurrent RevokeShareUseCase (DEF-124).
        Share parent = shareRepository.findByIdForUpdate(createCommand.tenantId(), parentShareId)
                .orElseThrow(() -> new IllegalArgumentException("parent share not found"));
        if (!parent.canReshare()) {
            throw new IllegalStateException("parent share does not allow reshare");
        }
        if (parent.status() != ShareStatus.ACTIVE) {
            throw new IllegalStateException("parent share is not active");
        }
        if (!parent.expireTime().isAfter(clock.instant())) {
            throw new IllegalStateException("parent share is expired");
        }
        if (parent.version() != command.parentVersion()) {
            throw new IllegalStateException("parent version conflict");
        }
        if (parent.shareDepth() >= MAX_SHARE_DEPTH) {
            throw new IllegalStateException("maximum share depth exceeded");
        }

        // DEF-114: Enforce caller ownership/recipient authorization on parent share.
        long callerId = createCommand.creatorUserId();
        boolean isCreator = parent.creatorUserId() == callerId;
        boolean isUserRecipient = parent.targetType() == ShareTargetType.USER && parent.targetId() == callerId;
        if (!isCreator && !isUserRecipient) {
            throw new SecurityException("IAM_SHARE_ACCESS_DENIED");
        }

        // DEF-114: Enforce strict resource, instance, scope, and expiration bounds against parent share.
        if (createCommand.resourceId() != parent.resourceId()
                || !Objects.equals(createCommand.resourceInstanceKey(), parent.resourceInstanceKey())
                || createCommand.scopeType() != parent.scopeType()) {
            throw new SecurityException("IAM_SHARE_PRIVILEGE_ESCALATION");
        }
        if (createCommand.expireAt().isAfter(parent.expireTime())) {
            throw new IllegalStateException("reshare expireAt cannot exceed parent expireTime");
        }
        validateScopeSubset(parent, createCommand);

        List<ShareAcl> parentAcls = shareAclRepository.findByShareId(createCommand.tenantId(), parentShareId);
        Set<Long> parentOperations = new HashSet<>();
        Map<Long, Map<Long, ShareAcl.ShareFieldPermission>> parentFieldRulesByOp = new HashMap<>();
        for (ShareAcl acl : parentAcls) {
            parentOperations.add(acl.operationId());
            if (!acl.fieldPermissions().isEmpty()) {
                Map<Long, ShareAcl.ShareFieldPermission> byField = new HashMap<>();
                for (ShareAcl.ShareFieldPermission fp : acl.fieldPermissions()) {
                    byField.put(fp.fieldId(), fp);
                }
                parentFieldRulesByOp.put(acl.operationId(), byField);
            }
        }
        List<Long> intersected = createCommand.operationIds().stream()
                .filter(parentOperations::contains)
                .distinct()
                .toList();
        if (intersected.isEmpty()) {
            throw new IllegalStateException("reshare has no overlapping operations");
        }

        // DEF-114: Bound child field grants strictly within parent field restrictions (never escalate).
        Set<Long> boundedOperations = new HashSet<>(intersected);
        List<CreateShareCommand.FieldGrant> boundedFields =
                boundFieldGrants(createCommand.fields(), boundedOperations, parentFieldRulesByOp);

        CreateShareCommand bounded = new CreateShareCommand(
                createCommand.tenantId(),
                parent.resourceId(),
                parent.resourceInstanceKey(),
                createCommand.targetType(),
                createCommand.targetId(),
                createCommand.creatorUserId(),
                parentShareId,
                createCommand.canReshare(),
                createCommand.expireAt(),
                intersected,
                boundedFields,
                createCommand.requestId(),
                parent.scopeType(),
                createCommand.folderPath(),
                createCommand.collectionResourceIds());
        return createShareUseCase.create(bounded);
    }

    private static void validateScopeSubset(Share parent, CreateShareCommand child) {
        if (parent.scopeType() == ShareScopeType.FOLDER_INHERITED) {
            String parentPath = parent.folderPath();
            String childPath = child.folderPath();
            if (parentPath == null || childPath == null || childPath.contains("..")) {
                throw new SecurityException("IAM_SHARE_PRIVILEGE_ESCALATION");
            }
            String normParent = parentPath.endsWith("/") ? parentPath : parentPath + "/";
            boolean sameOrSubpath = childPath.equals(parentPath) || childPath.startsWith(normParent);
            if (!sameOrSubpath) {
                throw new SecurityException("IAM_SHARE_PRIVILEGE_ESCALATION");
            }
        } else if (parent.scopeType() == ShareScopeType.COLLECTION) {
            Set<String> allowedIds = new HashSet<>(parent.collectionResourceIds());
            List<String> requestedIds = child.collectionResourceIds();
            if (requestedIds == null || requestedIds.isEmpty() || !allowedIds.containsAll(requestedIds)) {
                throw new SecurityException("IAM_SHARE_PRIVILEGE_ESCALATION");
            }
        }
    }

    private static List<CreateShareCommand.FieldGrant> boundFieldGrants(
            List<CreateShareCommand.FieldGrant> requestedFields,
            Set<Long> boundedOperations,
            Map<Long, Map<Long, ShareAcl.ShareFieldPermission>> parentFieldRulesByOp) {
        List<CreateShareCommand.FieldGrant> result = new ArrayList<>();
        Set<String> handledKeys = new HashSet<>();
        for (CreateShareCommand.FieldGrant field : requestedFields) {
            if (!boundedOperations.contains(field.operationId())) {
                continue;
            }
            Map<Long, ShareAcl.ShareFieldPermission> parentFields = parentFieldRulesByOp.get(field.operationId());
            if (parentFields == null) {
                result.add(field);
                continue;
            }
            ShareAcl.ShareFieldPermission parentRule = parentFields.get(field.fieldId());
            if (parentRule == null) {
                // Parent explicitly enumerated allowed fields and omitted this field -> do not escalate.
                continue;
            }
            boolean hidden = parentRule.hidden() || field.hidden();
            boolean readable = !hidden && parentRule.readable() && field.readable();
            boolean writable = !hidden && parentRule.writable() && field.writable();
            Long maskStrategyId = field.maskStrategyId() != null
                    ? field.maskStrategyId()
                    : parentRule.maskStrategyId();
            result.add(new CreateShareCommand.FieldGrant(
                    field.operationId(), field.fieldId(), readable, writable, hidden, maskStrategyId));
            handledKeys.add(field.operationId() + ":" + field.fieldId());
        }
        // Carry forward any parent restrictive (hidden/masked) field rules that the child omitted.
        for (Map.Entry<Long, Map<Long, ShareAcl.ShareFieldPermission>> entry : parentFieldRulesByOp.entrySet()) {
            long opId = entry.getKey();
            if (!boundedOperations.contains(opId)) {
                continue;
            }
            for (ShareAcl.ShareFieldPermission parentRule : entry.getValue().values()) {
                String key = opId + ":" + parentRule.fieldId();
                if (!handledKeys.contains(key) && (parentRule.hidden() || parentRule.maskStrategyId() != null)) {
                    result.add(new CreateShareCommand.FieldGrant(
                            opId,
                            parentRule.fieldId(),
                            parentRule.readable(),
                            parentRule.writable(),
                            parentRule.hidden(),
                            parentRule.maskStrategyId()));
                }
            }
        }
        return result;
    }
}
