package cc.ivera.iam.job.application.port.out;

import cc.ivera.iam.job.domain.model.JobExecutionResult;

/**
 * Outbound port invoking real downstream internal reconciliation endpoints (DEF-079).
 */
public interface DownstreamReconciliationClient {

    JobExecutionResult reconcileExpiredShares();

    JobExecutionResult reconcileOrphanSessions();

    JobExecutionResult reconcileStorageQuotas();
}
