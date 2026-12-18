package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.AuditChainPort;
import cc.ivera.iam.audit.domain.model.AuditChainAnchor;
import cc.ivera.iam.audit.domain.model.AuditChainRow;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditChainPersistenceMapper;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcAuditChainAdapter implements AuditChainPort {

    private final AuditChainPersistenceMapper mapper;

    public JdbcAuditChainAdapter(AuditChainPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<AuditChainAnchor> lockAnchor(long tenantId) {
        return Optional.ofNullable(mapper.selectAnchorForUpdate(tenantId));
    }

    @Override
    public Optional<AuditChainAnchor> findAnchor(long tenantId) {
        return Optional.ofNullable(mapper.selectAnchorForUpdate(tenantId));
    }

    @Override
    public void upsertAnchor(AuditChainAnchor anchor) {
        Objects.requireNonNull(anchor, "anchor must not be null");
        int updated = mapper.updateAnchor(
                anchor.tenantId(), anchor.lastDigest(), anchor.lastLogId(), anchor.version());
        if (updated == 1) {
            return;
        }
        try {
            int inserted = mapper.insertAnchor(anchor.tenantId(), anchor.lastDigest(), anchor.lastLogId());
            if (inserted != 1) {
                throw new IllegalStateException("audit chain anchor insert did not affect exactly one row");
            }
        } catch (DuplicateKeyException exception) {
            throw new IllegalStateException("audit chain anchor was modified concurrently", exception);
        }
    }

    @Override
    public List<AuditChainRow> chainWindow(long tenantId, long afterId, int limit) {
        return mapper.selectChainWindow(tenantId, afterId, limit);
    }
}
