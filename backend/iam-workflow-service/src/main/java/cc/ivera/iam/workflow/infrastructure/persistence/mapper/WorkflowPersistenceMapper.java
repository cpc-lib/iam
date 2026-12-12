package cc.ivera.iam.workflow.infrastructure.persistence.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface WorkflowPersistenceMapper {

    // ===== Model =====
    int insertModel(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("modelKey") String modelKey,
            @Param("modelName") String modelName,
            @Param("category") String category,
            @Param("description") String description,
            @Param("bpmnXml") String bpmnXml,
            @Param("status") String status,
            @Param("latestVersion") int latestVersion,
            @Param("version") long version,
            @Param("now") Instant now);

    WorkflowModelRow selectModelById(@Param("tenantId") long tenantId, @Param("id") long id);

    WorkflowModelRow selectModelByKey(@Param("tenantId") long tenantId, @Param("modelKey") String modelKey);

    List<WorkflowModelRow> selectModelsByTenant(@Param("tenantId") long tenantId, @Param("status") String status);

    int updateModelDraft(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("modelName") String modelName,
            @Param("category") String category,
            @Param("description") String description,
            @Param("bpmnXml") String bpmnXml,
            @Param("now") Instant now);

    int updateModelDeployment(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("status") String status,
            @Param("deploymentId") String deploymentId,
            @Param("processDefId") String processDefId,
            @Param("latestVersion") int latestVersion,
            @Param("now") Instant now);

    int updateModelStatus(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("status") String status,
            @Param("now") Instant now);

    // ===== Route Binding =====
    int insertRouteBinding(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("routeName") String routeName,
            @Param("requestType") String requestType,
            @Param("priority") int priority,
            @Param("matchConditionJson") String matchConditionJson,
            @Param("modelKey") String modelKey,
            @Param("processDefinitionKey") String processDefinitionKey,
            @Param("status") String status,
            @Param("version") long version,
            @Param("now") Instant now);

    WorkflowRouteBindingRow selectRouteBindingById(@Param("tenantId") long tenantId, @Param("id") long id);

    List<WorkflowRouteBindingRow> selectRouteBindingsByTenant(
            @Param("tenantId") long tenantId,
            @Param("requestType") String requestType,
            @Param("status") String status);

    List<WorkflowRouteBindingRow> selectActiveRouteBindingsByType(
            @Param("tenantId") long tenantId,
            @Param("requestType") String requestType);

    int updateRouteBinding(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("routeName") String routeName,
            @Param("requestType") String requestType,
            @Param("priority") int priority,
            @Param("matchConditionJson") String matchConditionJson,
            @Param("modelKey") String modelKey,
            @Param("processDefinitionKey") String processDefinitionKey,
            @Param("status") String status,
            @Param("now") Instant now);

    int deleteRouteBinding(@Param("tenantId") long tenantId, @Param("id") long id);

    // ===== Instance Ext =====
    int insertInstanceExt(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("processDefinitionId") String processDefinitionId,
            @Param("workflowKey") String workflowKey,
            @Param("workflowVersion") int workflowVersion,
            @Param("businessKey") String businessKey,
            @Param("requestType") String requestType,
            @Param("applicantUserId") long applicantUserId,
            @Param("targetId") long targetId,
            @Param("targetName") String targetName,
            @Param("justification") String justification,
            @Param("durationHours") int durationHours,
            @Param("status") String status,
            @Param("startedAt") Instant startedAt,
            @Param("version") long version);

    WorkflowInstanceExtRow selectInstanceExtByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId);

    WorkflowInstanceExtRow selectInstanceExtByBusinessKey(
            @Param("tenantId") long tenantId,
            @Param("businessKey") String businessKey);

    List<WorkflowInstanceExtRow> selectInstanceExtByApplicant(
            @Param("tenantId") long tenantId,
            @Param("applicantUserId") long applicantUserId,
            @Param("status") String status);

    List<WorkflowInstanceExtRow> selectInstanceExtByTenant(
            @Param("tenantId") long tenantId,
            @Param("status") String status);

    int updateInstanceExtStatus(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("completedAt") Instant completedAt);

    int updateInstanceExtRevision(
            @Param("tenantId") long tenantId,
            @Param("businessKey") String businessKey,
            @Param("justification") String justification,
            @Param("durationHours") int durationHours);

    // ===== CC Record =====
    int insertCcRecord(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("businessKey") String businessKey,
            @Param("activityId") String activityId,
            @Param("activityName") String activityName,
            @Param("ccUserId") long ccUserId,
            @Param("readStatus") String readStatus,
            @Param("createdAt") Instant createdAt);

    List<WorkflowCcRecordRow> selectCcByUser(
            @Param("tenantId") long tenantId,
            @Param("ccUserId") long ccUserId,
            @Param("readStatus") String readStatus);

    int markCcRead(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("ccUserId") long ccUserId,
            @Param("readAt") Instant readAt);

    // ===== Action Log =====
    int insertActionLog(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("businessKey") String businessKey,
            @Param("taskId") String taskId,
            @Param("activityId") String activityId,
            @Param("activityName") String activityName,
            @Param("actionType") String actionType,
            @Param("operatorUserId") long operatorUserId,
            @Param("targetUserId") Long targetUserId,
            @Param("comment") String comment,
            @Param("detailJson") String detailJson,
            @Param("createdAt") Instant createdAt);

    List<WorkflowActionLogRow> selectActionLogsByBusinessKey(
            @Param("tenantId") long tenantId,
            @Param("businessKey") String businessKey);

    List<WorkflowActionLogRow> selectActionLogsByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId);

    // ===== Outbox =====
    int insertOutbox(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("processInstanceId") String processInstanceId,
            @Param("businessKey") String businessKey,
            @Param("finalStatus") String finalStatus,
            @Param("finalApproverUserId") Long finalApproverUserId,
            @Param("finalComment") String finalComment,
            @Param("deliveryStatus") String deliveryStatus,
            @Param("retryCount") int retryCount,
            @Param("nextRetryAt") Instant nextRetryAt,
            @Param("now") Instant now);

    List<WorkflowCallbackOutboxRow> selectDuePendingOutbox(
            @Param("now") Instant now,
            @Param("limit") int limit);

    int markOutboxSent(@Param("id") long id, @Param("now") Instant now);

    int markOutboxRetryFailed(
            @Param("id") long id,
            @Param("retryCount") int retryCount,
            @Param("nextRetryAt") Instant nextRetryAt,
            @Param("deliveryStatus") String deliveryStatus,
            @Param("lastError") String lastError,
            @Param("now") Instant now);

    int deleteSentOutboxBefore(@Param("cutoff") Instant cutoff, @Param("limit") int limit);

    record WorkflowModelRow(
            long id,
            long tenantId,
            String modelKey,
            String modelName,
            String category,
            String description,
            String bpmnXml,
            String status,
            String latestDeploymentId,
            String latestProcessDefId,
            int latestVersion,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    record WorkflowRouteBindingRow(
            long id,
            long tenantId,
            String routeName,
            String requestType,
            int priority,
            String matchConditionJson,
            String modelKey,
            String processDefinitionKey,
            String status,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    record WorkflowInstanceExtRow(
            long id,
            long tenantId,
            String processInstanceId,
            String processDefinitionId,
            String workflowKey,
            int workflowVersion,
            String businessKey,
            String requestType,
            long applicantUserId,
            long targetId,
            String targetName,
            String justification,
            int durationHours,
            String status,
            Instant startedAt,
            Instant completedAt,
            long version) {
    }

    record WorkflowCcRecordRow(
            long id,
            long tenantId,
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            long ccUserId,
            String readStatus,
            Instant readAt,
            Instant createdAt) {
    }

    record WorkflowActionLogRow(
            long id,
            long tenantId,
            String processInstanceId,
            String businessKey,
            String taskId,
            String activityId,
            String activityName,
            String actionType,
            long operatorUserId,
            Long targetUserId,
            String comment,
            String detailJson,
            Instant createdAt) {
    }

    record WorkflowCallbackOutboxRow(
            long id,
            long tenantId,
            String idempotencyKey,
            String processInstanceId,
            String businessKey,
            String finalStatus,
            Long finalApproverUserId,
            String finalComment,
            String deliveryStatus,
            int retryCount,
            Instant nextRetryAt,
            String lastError,
            Instant createdAt,
            Instant updatedAt) {
    }
}
