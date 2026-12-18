package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.sharing.application.command.RevokeShareCommand;
import cc.ivera.iam.sharing.application.model.CreateShareResult;
import cc.ivera.iam.sharing.application.port.out.ShareAclEventAppender;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareProjectionEpochStore;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.application.port.out.ShareRevocationSecurityCoordinator;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class RevokeShareUseCase {

    private static final int MAX_CASCADE_DEPTH = 8;
    private static final int MAX_CASCADE_NODES = 1000;

    private final ShareRepository shareRepository;
    private final ShareAclRepository shareAclRepository;
    private final ShareProjectionEpochStore epochStore;
    private final ShareAclEventAppender eventAppender;
    private final ShareRevocationSecurityCoordinator revocationSecurityCoordinator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public RevokeShareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            ShareProjectionEpochStore epochStore,
            ShareAclEventAppender eventAppender,
            ShareRevocationSecurityCoordinator revocationSecurityCoordinator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.shareRepository = Objects.requireNonNull(shareRepository);
        this.shareAclRepository = shareAclRepository;
        this.epochStore = epochStore;
        this.eventAppender = eventAppender;
        this.revocationSecurityCoordinator = revocationSecurityCoordinator;
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateShareResult revoke(RevokeShareCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (command.revokedBy() != null) {
            Share existing = shareRepository.findByIdForUpdate(command.tenantId(), command.shareId())
                    .orElseThrow(() -> new IllegalArgumentException("share not found"));
            if (existing.creatorUserId() != command.revokedBy()) {
                throw new SecurityException("IAM_SHARE_ACCESS_DENIED");
            }
        } else {
            // Lock target share row when present to serialize against concurrent ReshareUseCase (DEF-124).
            shareRepository.findByIdForUpdate(command.tenantId(), command.shareId());
        }
        shareRepository.revoke(
                command.tenantId(),
                command.shareId(),
                ShareStatus.REVOKED,
                command.reason(),
                command.version(),
                command.revokedBy());
        Share share = shareRepository.findById(command.tenantId(), command.shareId())
                .orElseThrow(() -> new IllegalStateException("share not found after revoke"));

        Instant now = clock.instant();
        emitRevocationEvents(command.tenantId(), share, now);
        cascadeRevokeDescendants(command.tenantId(), share.id(), command.revokedBy(), now);

        if (command.revokedBy() != null && command.revokedBy() > 0) {
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    command.revokedBy(),
                    "REVOKE",
                    "SHARE",
                    share.id(),
                    Map.of("resourceId", share.resourceId()),
                    null,
                    null));
        }

        return new CreateShareResult(share.id(), share.status(), share.version());
    }

    private void cascadeRevokeDescendants(long tenantId, long rootShareId, Long revokedBy, Instant now) {
        Deque<long[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        visited.add(rootShareId);
        queue.add(new long[]{rootShareId, 0});
        int processed = 0;

        while (!queue.isEmpty() && processed < MAX_CASCADE_NODES) {
            long[] current = queue.poll();
            long parentId = current[0];
            int depth = (int) current[1];
            if (depth >= MAX_CASCADE_DEPTH) {
                continue;
            }
            List<Share> children = shareRepository.findActiveChildrenForUpdate(tenantId, parentId);
            for (Share child : children) {
                if (!visited.add(child.id())) {
                    continue;
                }
                if (++processed > MAX_CASCADE_NODES) {
                    break;
                }
                shareRepository.revoke(
                        tenantId,
                        child.id(),
                        ShareStatus.REVOKED,
                        "PARENT_SHARE_REVOKED",
                        child.version(),
                        revokedBy);
                Share revokedChild = shareRepository.findById(tenantId, child.id()).orElse(child);
                emitRevocationEvents(tenantId, revokedChild, now);
                queue.add(new long[]{child.id(), depth + 1});
            }
        }
    }

    private void emitRevocationEvents(long tenantId, Share share, Instant now) {
        if (shareAclRepository != null && epochStore != null) {
            List<Long> operationIds = shareAclRepository
                    .findOperationIdsByShareId(tenantId, share.id());
            long epoch = epochStore.nextEpoch(tenantId, share.resourceId());
            if (eventAppender != null && operationIds != null && !operationIds.isEmpty()) {
                eventAppender.appendRevoked(share, operationIds, epoch, now);
            }
            if (revocationSecurityCoordinator != null) {
                revocationSecurityCoordinator.coordinateRevocation(tenantId, share.resourceId(), epoch);
            }
        }
    }
}
