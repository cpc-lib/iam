package cc.ivera.iam.job.infrastructure.persistence;

import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.job.domain.model.JobExecutionStatus;
import cc.ivera.iam.job.infrastructure.persistence.row.JobExecutionLogRow;
import cc.ivera.iam.job.infrastructure.persistence.mapper.JobPersistenceMapper;

import java.util.List;
import java.util.Optional;

public class JdbcJobExecutionLogRepository implements JobExecutionLogRepository {

    private final JobPersistenceMapper mapper;

    public JdbcJobExecutionLogRepository(JobPersistenceMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void insert(JobExecutionLog log) {
        JobExecutionLogRow row = new JobExecutionLogRow(
                log.getId(),
                log.getJobCode(),
                log.getExecutionId(),
                log.getInitiatorTenantId(),
                log.getStatus().name(),
                log.getStartTime(),
                log.getEndTime(),
                log.getItemsProcessed(),
                log.getItemsConverged(),
                log.getErrorMessage(),
                log.getCreatedAt());
        mapper.insertExecutionLog(row);
    }

    @Override
    public void update(JobExecutionLog log) {
        JobExecutionLogRow row = new JobExecutionLogRow(
                log.getId(),
                log.getJobCode(),
                log.getExecutionId(),
                log.getInitiatorTenantId(),
                log.getStatus().name(),
                log.getStartTime(),
                log.getEndTime(),
                log.getItemsProcessed(),
                log.getItemsConverged(),
                log.getErrorMessage(),
                log.getCreatedAt());
        mapper.updateExecutionLog(row);
    }

    @Override
    public List<JobExecutionLog> findByJobCode(String jobCode, int limit) {
        return mapper.findExecutionLogsByCode(jobCode, limit).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public Optional<JobExecutionLog> findById(long id) {
        JobExecutionLogRow row = mapper.findExecutionLogById(id);
        return Optional.ofNullable(row).map(this::toDomain);
    }

    private JobExecutionLog toDomain(JobExecutionLogRow row) {
        return new JobExecutionLog(
                row.id(),
                row.jobCode(),
                row.executionId(),
                row.initiatorTenantId(),
                JobExecutionStatus.valueOf(row.status()),
                row.startTime(),
                row.endTime(),
                row.itemsProcessed(),
                row.itemsConverged(),
                row.errorMessage(),
                row.createdAt());
    }
}
