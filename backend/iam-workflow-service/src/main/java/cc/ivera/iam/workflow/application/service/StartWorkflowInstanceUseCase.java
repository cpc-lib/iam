package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import cc.ivera.iam.workflow.domain.model.WorkflowRouteBinding;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Starts a Flowable approval process instance under strict Fail-Closed routing.
 */
public class StartWorkflowInstanceUseCase {

    private final ManageWorkflowRouteUseCase routeUseCase;
    private final FlowableEnginePort flowableEnginePort;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public StartWorkflowInstanceUseCase(
            ManageWorkflowRouteUseCase routeUseCase,
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.routeUseCase = Objects.requireNonNull(routeUseCase);
        this.flowableEnginePort = Objects.requireNonNull(flowableEnginePort);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public WorkflowInstanceExt startInstance(StartCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        // Strict Fail-Closed: block submission if no active published workflow matches
        WorkflowRouteBinding route = routeUseCase.matchActiveRoute(
                        command.tenantId(),
                        command.requestType(),
                        command.targetId(),
                        command.durationHours(),
                        command.applicantDepartmentId(),
                        command.applicantPositionId())
                .orElseThrow(() -> new IllegalStateException(
                        "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: no active workflow route configured for requestType="
                                + command.requestType()));

        String businessKey = Long.toUnsignedString(command.requestId());
        // 至少一次投递：同一 requestId 的重放直接返回既有实例，绝不重复启动流程实例。
        java.util.Optional<WorkflowInstanceExt> existing =
                instanceExtRepository.findByBusinessKey(command.tenantId(), businessKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("tenantId", command.tenantId());
        variables.put("requestId", command.requestId());
        variables.put("businessKey", businessKey);
        variables.put("requestType", command.requestType());
        variables.put("applicantUserId", Long.toUnsignedString(command.applicantUserId()));
        variables.put("applicantUserIdLong", command.applicantUserId());
        if (command.applicantDepartmentId() != null) {
            variables.put("applicantDepartmentId", command.applicantDepartmentId());
        }
        if (command.applicantPositionId() != null) {
            variables.put("applicantPositionId", command.applicantPositionId());
        }
        variables.put("targetId", command.targetId());
        variables.put("targetName", command.targetName());
        variables.put("justification", command.justification());
        variables.put("durationHours", command.durationHours());
        variables.put("riskLevel", command.durationHours() > 168 ? "HIGH" : "NORMAL");
        variables.put("decision", "PENDING");
        variables.put("approved", Boolean.FALSE);
        variables.put("rejected", Boolean.FALSE);

        FlowableEnginePort.StartedProcessResult started = flowableEnginePort.startProcessByKey(
                command.tenantId(),
                route.processDefinitionKey(),
                businessKey,
                variables);

        Instant now = clock.instant();
        WorkflowInstanceExt ext = new WorkflowInstanceExt(
                idGenerator.nextId(),
                command.tenantId(),
                started.processInstanceId(),
                started.processDefinitionId(),
                started.processDefinitionKey(),
                started.version(),
                businessKey,
                command.requestType(),
                command.applicantUserId(),
                command.targetId(),
                command.targetName(),
                command.justification(),
                command.durationHours(),
                WorkflowInstanceStatus.IN_PROGRESS,
                now,
                null,
                1L);
        instanceExtRepository.save(ext);

        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                command.tenantId(),
                started.processInstanceId(),
                businessKey,
                null,
                "startEvent",
                "发起申请",
                "SUBMIT",
                command.applicantUserId(),
                null,
                command.justification(),
                null,
                now));
        return ext;
    }

    public record StartCommand(
            long tenantId,
            long requestId,
            long applicantUserId,
            Long applicantDepartmentId,
            Long applicantPositionId,
            String requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours) {
    }
}
