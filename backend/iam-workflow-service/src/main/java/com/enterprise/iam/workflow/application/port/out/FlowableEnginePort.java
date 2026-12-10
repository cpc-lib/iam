package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.AddSignMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.ReturnTargetType;
import com.enterprise.iam.workflow.domain.model.WorkflowHighlightData;
import com.enterprise.iam.workflow.domain.model.WorkflowTaskItem;

import java.util.List;
import java.util.Map;

public interface FlowableEnginePort {

    DeploymentResult deployBpmn(long tenantId, String modelKey, String modelName, String bpmnXml);

    StartedProcessResult startProcessByKey(
            long tenantId,
            String processDefinitionKey,
            String businessKey,
            Map<String, Object> variables);

    List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId);

    List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId);

    TaskContext getActiveTask(long tenantId, String taskId);

    TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment);

    TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment);

    List<ReturnableNode> listReturnableNodes(long tenantId, String taskId);

    TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment);

    TaskOperationResult resubmitReturnedProcess(
            long tenantId,
            String processInstanceId,
            long applicantUserId,
            String justification,
            int durationHours);

    void transferTask(long tenantId, String taskId, long operatorUserId, long targetUserId, String comment);

    void addSignTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            AddSignMode mode,
            List<Long> additionalUserIds,
            String comment);

    void cancelProcess(long tenantId, String processInstanceId, long operatorUserId, String reason);

    String getProcessBpmnXml(String processDefinitionId);

    WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId);

    List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey);

    record DeploymentResult(
            String deploymentId,
            String processDefinitionId,
            String processDefinitionKey,
            int version) {
    }

    record StartedProcessResult(
            String processInstanceId,
            String processDefinitionId,
            String processDefinitionKey,
            int version) {
    }

    record TaskContext(
            String taskId,
            String processInstanceId,
            String processDefinitionId,
            String businessKey,
            String activityId,
            String activityName,
            String assigneeUserId,
            String ownerUserId,
            String delegationState,
            long applicantUserId,
            ApprovalNodeExtension nodeExtension) {
    }

    record TaskOperationResult(
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            boolean processCompleted,
            String finalStatus) {
    }

    record ReturnableNode(
            String activityId,
            String activityName,
            String nodeType) {
    }
}
