package cc.ivera.iam.job.application.service;

import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.domain.model.JobExecutionLog;

import java.util.List;

public class ListJobExecutionsUseCase {

    private final JobExecutionLogRepository jobExecutionLogRepository;

    public ListJobExecutionsUseCase(JobExecutionLogRepository jobExecutionLogRepository) {
        this.jobExecutionLogRepository = jobExecutionLogRepository;
    }

    private static final int MAX_LIMIT = 200;

    public List<JobExecutionLog> listExecutions(String jobCode, int limit) {
        int clamped = Math.min(MAX_LIMIT, Math.max(1, limit));
        return jobExecutionLogRepository.findByJobCode(jobCode, clamped);
    }
}
