package cc.ivera.iam.workflow.infrastructure.persistence.mapper;

import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeAfterAddSignRow;
import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeDefinitionRow;
import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeNodeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeOverdueTaskRow;
import cc.ivera.iam.workflow.infrastructure.persistence.row.NativeTaskRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface NativeEnginePersistenceMapper {

    // ===== Definition =====
    Integer selectMaxDefinitionVersion(@Param("tenantId") long tenantId, @Param("processDefKey") String processDefKey);

    int insertDefinition(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processDefId") String processDefId,
            @Param("processDefKey") String processDefKey,
            @Param("modelName") String modelName,
            @Param("defVersion") int defVersion,
            @Param("deploymentId") String deploymentId,
            @Param("bpmnXml") String bpmnXml,
            @Param("now") Instant now);

    NativeDefinitionRow selectDefinitionById(@Param("processDefId") String processDefId);

    NativeDefinitionRow selectLatestDefinitionByKey(
            @Param("tenantId") long tenantId,
            @Param("processDefKey") String processDefKey);

    // ===== Instance =====
    int insertInstance(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("processDefId") String processDefId,
            @Param("processDefKey") String processDefKey,
            @Param("defVersion") int defVersion,
            @Param("businessKey") String businessKey,
            @Param("applicantUserId") long applicantUserId,
            @Param("status") String status,
            @Param("variablesJson") String variablesJson,
            @Param("completedFlowsJson") String completedFlowsJson,
            @Param("startedAt") Instant startedAt);

    NativeInstanceRow selectInstanceByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId);

    int updateInstanceState(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("variablesJson") String variablesJson,
            @Param("completedFlowsJson") String completedFlowsJson,
            @Param("completedAt") Instant completedAt);

    // ===== Node Instance =====
    int insertNodeInstance(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("activityId") String activityId,
            @Param("activityName") String activityName,
            @Param("nodeType") String nodeType,
            @Param("approvalMode") String approvalMode,
            @Param("quorumThreshold") int quorumThreshold,
            @Param("totalTasks") int totalTasks,
            @Param("nextActivityOverride") String nextActivityOverride,
            @Param("status") String status,
            @Param("loopRound") int loopRound,
            @Param("startedAt") Instant startedAt);

    NativeNodeInstanceRow selectNodeInstanceById(@Param("tenantId") long tenantId, @Param("id") long id);

    List<NativeNodeInstanceRow> selectNodeInstancesByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId);

    Integer selectMaxLoopRound(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("activityId") String activityId);

    int updateNodeInstanceCountsAndStatus(
            @Param("tenantId") long tenantId,
            @Param("id") long id,
            @Param("approvedCount") int approvedCount,
            @Param("rejectedCount") int rejectedCount,
            @Param("status") String status,
            @Param("completedAt") Instant completedAt);

    int cancelActiveNodesByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("completedAt") Instant completedAt);

    // ===== Task =====
    int insertTask(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("taskId") String taskId,
            @Param("processInstanceId") String processInstanceId,
            @Param("nodeInstanceId") long nodeInstanceId,
            @Param("activityId") String activityId,
            @Param("activityName") String activityName,
            @Param("assigneeUserId") String assigneeUserId,
            @Param("ownerUserId") String ownerUserId,
            @Param("delegationState") String delegationState,
            @Param("taskKind") String taskKind,
            @Param("status") String status,
            @Param("createdAt") Instant createdAt);

    NativeTaskRow selectTaskByTaskId(@Param("tenantId") long tenantId, @Param("taskId") String taskId);

    List<NativeTaskRow> selectPendingTasksByAssignee(
            @Param("tenantId") long tenantId,
            @Param("assigneeUserId") String assigneeUserId);

    List<NativeTaskRow> selectHandledTasksByAssignee(
            @Param("tenantId") long tenantId,
            @Param("assigneeUserId") String assigneeUserId);

    List<NativeTaskRow> selectPendingTasksByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId);

    int completeTask(
            @Param("tenantId") long tenantId,
            @Param("taskId") String taskId,
            @Param("status") String status,
            @Param("comment") String comment,
            @Param("completedAt") Instant completedAt,
            @Param("expectedVersion") long expectedVersion);

    int cancelPendingTasksByNode(
            @Param("tenantId") long tenantId,
            @Param("nodeInstanceId") long nodeInstanceId,
            @Param("status") String status,
            @Param("completedAt") Instant completedAt);

    int cancelPendingTasksByPid(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("completedAt") Instant completedAt);

    int updateTaskAssigneeAndDelegation(
            @Param("tenantId") long tenantId,
            @Param("taskId") String taskId,
            @Param("assigneeUserId") String assigneeUserId,
            @Param("ownerUserId") String ownerUserId,
            @Param("delegationState") String delegationState,
            @Param("expectedVersion") long expectedVersion);

    // ===== After Add-Sign Queue =====
    int insertAfterAddSign(
            @Param("id") long id,
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("sourceNodeInstId") long sourceNodeInstId,
            @Param("seqNo") int seqNo,
            @Param("injectedActivityId") String injectedActivityId,
            @Param("injectedName") String injectedName,
            @Param("assigneeUserId") String assigneeUserId,
            @Param("createdAt") Instant createdAt);

    List<NativeAfterAddSignRow> selectUnconsumedAfterAddSigns(
            @Param("tenantId") long tenantId,
            @Param("processInstanceId") String processInstanceId,
            @Param("sourceNodeInstId") long sourceNodeInstId);

    int markAfterAddSignConsumed(@Param("id") long id);

    List<NativeOverdueTaskRow> selectOverduePendingTasks(
            @Param("now") Instant now,
            @Param("limit") int limit);

    int clearTaskDueAt(
            @Param("tenantId") long tenantId,
            @Param("taskId") String taskId);

    int updateTaskDeadline(
            @Param("tenantId") long tenantId,
            @Param("taskId") String taskId,
            @Param("dueAt") Instant dueAt,
            @Param("timeoutAction") String timeoutAction);
}
