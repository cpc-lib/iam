package cc.ivera.iam.audit.infrastructure.persistence.mapper;

import cc.ivera.iam.audit.domain.model.AuditChainAnchor;
import cc.ivera.iam.audit.domain.model.AuditChainRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuditChainPersistenceMapper {

    AuditChainAnchor selectAnchorForUpdate(@Param("tenantId") long tenantId);

    int insertAnchor(
            @Param("tenantId") long tenantId,
            @Param("lastDigest") String lastDigest,
            @Param("lastLogId") long lastLogId);

    int updateAnchor(
            @Param("tenantId") long tenantId,
            @Param("lastDigest") String lastDigest,
            @Param("lastLogId") long lastLogId,
            @Param("version") long version);

    List<AuditChainRow> selectChainWindow(
            @Param("tenantId") long tenantId,
            @Param("afterId") long afterId,
            @Param("limit") int limit);
}
