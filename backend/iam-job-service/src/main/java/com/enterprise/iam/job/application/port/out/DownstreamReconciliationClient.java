package com.enterprise.iam.job.application.port.out;

import com.enterprise.iam.job.domain.model.JobExecutionResult;

/**
 * Outbound port invoking real downstream internal reconciliation endpoints (DEF-079).
 */
public interface DownstreamReconciliationClient {

    JobExecutionResult reconcileExpiredShares();

    JobExecutionResult reconcileOrphanSessions();

    JobExecutionResult reconcileStorageQuotas();
}
