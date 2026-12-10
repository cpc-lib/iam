package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.WorkflowActionLog;

import java.util.List;

public interface WorkflowActionLogRepository {

    void save(WorkflowActionLog log);

    List<WorkflowActionLog> findByBusinessKey(long tenantId, String businessKey);

    List<WorkflowActionLog> findByProcessInstanceId(long tenantId, String processInstanceId);
}
