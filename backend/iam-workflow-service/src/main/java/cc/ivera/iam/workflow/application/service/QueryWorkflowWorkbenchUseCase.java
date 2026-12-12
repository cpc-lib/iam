package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowCcRecord;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

public final class QueryWorkflowWorkbenchUseCase {

    private final FlowableEnginePort flowableEnginePort;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final WorkflowCcRepository ccRepository;
    private final Clock clock;

    public QueryWorkflowWorkbenchUseCase(
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            WorkflowCcRepository ccRepository,
            Clock clock) {
        this.flowableEnginePort = Objects.requireNonNull(flowableEnginePort);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.ccRepository = Objects.requireNonNull(ccRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    public List<WorkflowTaskItem> listPendingTasks(long tenantId, long userId) {
        return flowableEnginePort.listPendingTasks(tenantId, userId);
    }

    public List<WorkflowTaskItem> listHandledTasks(long tenantId, long userId) {
        return flowableEnginePort.listHandledTasks(tenantId, userId);
    }

    public List<WorkflowInstanceExt> listMySubmitted(long tenantId, long applicantUserId, String status) {
        return instanceExtRepository.findByApplicant(tenantId, applicantUserId, status);
    }

    public List<WorkflowInstanceExt> listAllInstances(long tenantId, String status) {
        return instanceExtRepository.findByTenant(tenantId, status);
    }

    public List<WorkflowCcRecord> listMyCcRecords(long tenantId, long userId, String readStatus) {
        return ccRepository.findByUser(tenantId, userId, readStatus);
    }

    public boolean markCcRead(long tenantId, long ccId, long userId) {
        return ccRepository.markRead(tenantId, ccId, userId, clock.instant());
    }

    public InstanceDetailView getInstanceDetail(long tenantId, String businessKey) {
        WorkflowInstanceExt ext = instanceExtRepository.findByBusinessKey(tenantId, businessKey)
                .orElseThrow(() -> new IllegalArgumentException("Workflow instance not found"));
        List<WorkflowActionLog> logs = actionLogRepository.findByBusinessKey(tenantId, businessKey);
        String bpmnXml = flowableEnginePort.getProcessBpmnXml(ext.processDefinitionId());
        WorkflowHighlightData highlight = flowableEnginePort.getHighlightData(tenantId, ext.processInstanceId());
        return new InstanceDetailView(ext, logs, bpmnXml, highlight);
    }

    /**
     * Participant-scoped workflow detail query (DEF-098): allows the applicant, past/present assignees,
     * action operators/targets, and CC recipients to inspect their own workflow instance without granting
     * tenant-wide {@code workflow-instance:read-all} privileges (preserving DEF-053 isolation).
     */
    public InstanceDetailView getInstanceDetailForParticipant(long tenantId, String businessKey, long callerUserId) {
        if (callerUserId <= 0) {
            throw new SecurityException("IAM_WORKFLOW_ACCESS_DENIED");
        }
        WorkflowInstanceExt ext = instanceExtRepository.findByBusinessKey(tenantId, businessKey)
                .orElseThrow(() -> new IllegalArgumentException("Workflow instance not found"));
        List<WorkflowActionLog> logs = actionLogRepository.findByBusinessKey(tenantId, businessKey);
        if (!isParticipant(tenantId, businessKey, callerUserId, ext, logs)) {
            throw new SecurityException("IAM_WORKFLOW_ACCESS_DENIED");
        }
        String bpmnXml = flowableEnginePort.getProcessBpmnXml(ext.processDefinitionId());
        WorkflowHighlightData highlight = flowableEnginePort.getHighlightData(tenantId, ext.processInstanceId());
        return new InstanceDetailView(ext, logs, bpmnXml, highlight);
    }

    private boolean isParticipant(
            long tenantId,
            String businessKey,
            long callerUserId,
            WorkflowInstanceExt ext,
            List<WorkflowActionLog> logs) {
        if (ext.applicantUserId() == callerUserId) {
            return true;
        }
        if (logs.stream().anyMatch(log ->
                log.operatorUserId() == callerUserId || Objects.equals(log.targetUserId(), callerUserId))) {
            return true;
        }
        if (flowableEnginePort.listPendingTasks(tenantId, callerUserId).stream()
                .anyMatch(t -> businessKey.equals(t.businessKey()))) {
            return true;
        }
        if (flowableEnginePort.listHandledTasks(tenantId, callerUserId).stream()
                .anyMatch(t -> businessKey.equals(t.businessKey()))) {
            return true;
        }
        return ccRepository.findByUser(tenantId, callerUserId, null).stream()
                .anyMatch(cc -> businessKey.equals(cc.businessKey()));
    }

    public record InstanceDetailView(
            WorkflowInstanceExt instance,
            List<WorkflowActionLog> actionLogs,
            String bpmnXml,
            WorkflowHighlightData highlight) {
    }
}
