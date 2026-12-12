package cc.ivera.iam.sharing.application.port.out;

import cc.ivera.iam.sharing.domain.model.ShareAcl;

import java.util.List;

public interface ShareAclRepository {

    List<ShareAcl> saveAll(List<ShareAcl> acls);

    List<ShareAcl> findByShareId(long tenantId, long shareId);

    default List<Long> findOperationIdsByShareId(long tenantId, long shareId) {
        return findByShareId(tenantId, shareId).stream()
                .map(ShareAcl::operationId)
                .distinct()
                .sorted()
                .toList();
    }
}
