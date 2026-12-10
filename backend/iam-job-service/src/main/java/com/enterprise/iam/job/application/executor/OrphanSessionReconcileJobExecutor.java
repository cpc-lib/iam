package com.enterprise.iam.job.application.executor;

import com.enterprise.iam.job.application.port.out.DownstreamReconciliationClient;
import com.enterprise.iam.job.application.port.out.JobExecutor;
import com.enterprise.iam.job.domain.model.JobExecutionResult;

public class OrphanSessionReconcileJobExecutor implements JobExecutor {

    public static final String JOB_CODE = "ORPHAN_SESSION_RECONCILE";

    private final DownstreamReconciliationClient reconciliationClient;

    public OrphanSessionReconcileJobExecutor() {
        this(null);
    }

    public OrphanSessionReconcileJobExecutor(DownstreamReconciliationClient reconciliationClient) {
        this.reconciliationClient = reconciliationClient;
    }

    @Override
    public String jobCode() {
        return JOB_CODE;
    }

    @Override
    public JobExecutionResult execute() {
        if (reconciliationClient == null) {
            return JobExecutionResult.failure("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED: iam-auth-service");
        }
        return reconciliationClient.reconcileOrphanSessions();
    }
}
