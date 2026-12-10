package com.enterprise.iam.audit.infrastructure.config;

import com.enterprise.iam.audit.application.port.out.AuditArchiveSweepPort;
import com.enterprise.iam.audit.application.service.AuditArchiveExportUseCase;
import com.enterprise.iam.audit.infrastructure.archive.AuditColdArchiveJob;
import com.enterprise.iam.audit.infrastructure.persistence.JdbcAuditArchiveSweepAdapter;
import com.enterprise.iam.audit.infrastructure.persistence.mapper.AuditLogPersistenceMapper;
import com.enterprise.iam.lock.DistributedLockPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * Wires the scheduled cold-archive sweep. Disabled unless both the audit module
 * and {@code iam.audit.archive.sweep.enabled} are true (Fail-Closed default).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.audit", name = {"enabled", "archive.sweep.enabled"}, havingValue = "true")
@EnableScheduling
public class AuditArchiveSweepConfiguration {

    @Bean
    public AuditArchiveSweepPort auditArchiveSweepPort(AuditLogPersistenceMapper mapper) {
        return new JdbcAuditArchiveSweepAdapter(mapper);
    }

    @Bean
    public AuditColdArchiveJob auditColdArchiveJob(
            AuditArchiveSweepPort auditArchiveSweepPort,
            AuditArchiveExportUseCase auditArchiveExportUseCase,
            Clock auditClock,
            @Value("${iam.audit.archive.sweep.retention-days:90}") int retentionDays,
            @Value("${iam.audit.archive.sweep.window-days:2}") int windowDays,
            @Value("${iam.audit.archive.sweep.slice-days:1}") int sliceDays,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new AuditColdArchiveJob(
                auditArchiveSweepPort, auditArchiveExportUseCase, auditClock,
                retentionDays, windowDays, sliceDays,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }
}
