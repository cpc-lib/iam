package cc.ivera.iam.job.application.port.out;

import cc.ivera.iam.job.domain.model.JobExecutionResult;

public interface JobExecutor {

    String jobCode();

    JobExecutionResult execute();
}
