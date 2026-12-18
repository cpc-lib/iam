package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.domain.model.Share;

import java.util.List;
import java.util.Objects;

/**
 * Lists the current share slots visible to the calling subject: shares created by the
 * subject or directly targeted at the subject as a USER (DEF-178).
 */
public final class ListSharesUseCase {

    private final ShareRepository shareRepository;

    public ListSharesUseCase(ShareRepository shareRepository) {
        this.shareRepository = Objects.requireNonNull(shareRepository);
    }

    public List<Share> listForSubject(long tenantId, long subjectId) {
        if (tenantId <= 0 || subjectId <= 0) {
            throw new IllegalArgumentException("tenantId and subjectId must be positive");
        }
        return shareRepository.listForSubject(tenantId, subjectId);
    }
}
