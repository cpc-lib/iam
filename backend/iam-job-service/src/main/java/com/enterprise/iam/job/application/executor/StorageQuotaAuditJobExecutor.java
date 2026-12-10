package com.enterprise.iam.job.application.executor;

import com.enterprise.iam.job.application.port.out.DownstreamReconciliationClient;
import com.enterprise.iam.job.application.port.out.JobExecutor;
import com.enterprise.iam.job.domain.model.JobExecutionResult;

public class StorageQuotaAuditJobExecutor implements JobExecutor {

    public static final String JOB_CODE = "STORAGE_QUOTA_AUDIT";

    private final DownstreamReconciliationClient reconciliationClient;

    public StorageQuotaAuditJobExecutor() {
        this(null);
    }

    public StorageQuotaAuditJobExecutor(DownstreamReconciliationClient reconciliationClient) {
        this.reconciliationClient = reconciliationClient;
    }

    @Override
    public String jobCode() {
        return JOB_CODE;
    }

    @Override
    public JobExecutionResult execute() {
        if (reconciliationClient == null) {
            return JobExecutionResult.failure("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED: iam-file-service");
        }
        return reconciliationClient.reconcileStorageQuotas();
    }
}
