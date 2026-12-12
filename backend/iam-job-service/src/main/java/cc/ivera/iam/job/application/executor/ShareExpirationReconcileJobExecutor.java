package cc.ivera.iam.job.application.executor;

import cc.ivera.iam.job.application.port.out.DownstreamReconciliationClient;
import cc.ivera.iam.job.application.port.out.JobExecutor;
import cc.ivera.iam.job.domain.model.JobExecutionResult;

public class ShareExpirationReconcileJobExecutor implements JobExecutor {

    public static final String JOB_CODE = "SHARE_EXPIRATION_RECONCILE";

    private final DownstreamReconciliationClient reconciliationClient;

    public ShareExpirationReconcileJobExecutor() {
        this(null);
    }

    public ShareExpirationReconcileJobExecutor(DownstreamReconciliationClient reconciliationClient) {
        this.reconciliationClient = reconciliationClient;
    }

    @Override
    public String jobCode() {
        return JOB_CODE;
    }

    @Override
    public JobExecutionResult execute() {
        if (reconciliationClient == null) {
            return JobExecutionResult.failure("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED: iam-sharing-service");
        }
        return reconciliationClient.reconcileExpiredShares();
    }
}
