package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowModelRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowModel;
import cc.ivera.iam.workflow.domain.model.WorkflowModelStatus;
import cc.ivera.iam.workflow.domain.service.BpmnSecurityValidator;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class ManageWorkflowModelUseCase {

    private final WorkflowModelRepository modelRepository;
    private final FlowableEnginePort flowableEnginePort;
    private final BpmnSecurityValidator securityValidator;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageWorkflowModelUseCase(
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            BpmnSecurityValidator securityValidator,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(modelRepository, flowableEnginePort, securityValidator, idGenerator, clock, null);
    }

    public ManageWorkflowModelUseCase(
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            BpmnSecurityValidator securityValidator,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.modelRepository = Objects.requireNonNull(modelRepository);
        this.flowableEnginePort = Objects.requireNonNull(flowableEnginePort);
        this.securityValidator = Objects.requireNonNull(securityValidator);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
    }

    public List<WorkflowModel> listModels(long tenantId, String status) {
        return modelRepository.findByTenant(tenantId, status);
    }

    public WorkflowModel getModel(long tenantId, long id) {
        return modelRepository.findById(tenantId, id)
                .orElseThrow(() -> new IllegalArgumentException("Workflow model not found"));
    }

    public BpmnSecurityValidator.ValidationResult validateBpmn(String bpmnXml) {
        return securityValidator.validate(bpmnXml);
    }

    @Transactional
    public WorkflowModel createModel(
            long tenantId,
            String modelKey,
            String modelName,
            String category,
            String description,
            String bpmnXml) {
        if (modelKey == null || modelKey.isBlank()) {
            throw new IllegalArgumentException("modelKey must not be blank");
        }
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("modelName must not be blank");
        }
        if (modelRepository.findByKey(tenantId, modelKey.trim()).isPresent()) {
            throw new IllegalStateException("IAM_WORKFLOW_MODEL_EXISTS: modelKey already exists");
        }
        BpmnSecurityValidator.ValidationResult validation = securityValidator.validate(bpmnXml);
        if (!validation.valid()) {
            throw new IllegalArgumentException("IAM_WORKFLOW_BPMN_SECURITY_VIOLATION: " + String.join("; ", validation.errors()));
        }

        Instant now = clock.instant();
        WorkflowModel model = new WorkflowModel(
                idGenerator.nextId(),
                tenantId,
                modelKey.trim(),
                modelName.trim(),
                (category == null || category.isBlank()) ? "PERMISSION_APPROVAL" : category.trim(),
                description == null ? "" : description.trim(),
                bpmnXml,
                WorkflowModelStatus.DRAFT,
                null,
                null,
                0,
                1L,
                now,
                now);
        WorkflowModel saved = modelRepository.save(model);
        if (auditEventRecorder != null && tenantId > 0) {
            String mdcUser = org.slf4j.MDC.get("userId");
            long actorId = (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$"))
                    ? Long.parseLong(mdcUser)
                    : 1L;
            java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("modelKey", saved.modelKey());
            detail.put("modelName", saved.modelName());
            if (mdcUser == null || !mdcUser.matches("^[1-9][0-9]{0,18}$")) {
                detail.put("actorType", "SYSTEM");
            }
            auditEventRecorder.record(new AuditEvent(
                    tenantId, actorId, "WORKFLOW_MODEL_CREATE", "WORKFLOW_MODEL", saved.id(),
                    detail, null, now));
        }
        return saved;
    }

    public WorkflowModel updateModel(
            long tenantId,
            long id,
            String modelName,
            String category,
            String description,
            String bpmnXml) {
        WorkflowModel existing = getModel(tenantId, id);
        BpmnSecurityValidator.ValidationResult validation = securityValidator.validate(bpmnXml);
        if (!validation.valid()) {
            throw new IllegalArgumentException("IAM_WORKFLOW_BPMN_SECURITY_VIOLATION: " + String.join("; ", validation.errors()));
        }
        Instant now = clock.instant();
        boolean ok = modelRepository.updateDraft(
                tenantId,
                existing.id(),
                (modelName == null || modelName.isBlank()) ? existing.modelName() : modelName.trim(),
                (category == null || category.isBlank()) ? existing.category() : category.trim(),
                description == null ? existing.description() : description.trim(),
                bpmnXml,
                now);
        if (!ok) {
            throw new IllegalStateException("Failed to update workflow model");
        }
        return getModel(tenantId, id);
    }

    @Transactional(rollbackFor = Exception.class)
    public WorkflowModel publishModel(long tenantId, long id) {
        WorkflowModel model = getModel(tenantId, id);
        BpmnSecurityValidator.ValidationResult validation = securityValidator.validate(model.bpmnXml());
        if (!validation.valid()) {
            throw new IllegalArgumentException("IAM_WORKFLOW_BPMN_SECURITY_VIOLATION: " + String.join("; ", validation.errors()));
        }
        FlowableEnginePort.DeploymentResult deployed = flowableEnginePort.deployBpmn(
                tenantId, model.modelKey(), model.modelName(), model.bpmnXml());
        Instant now = clock.instant();
        modelRepository.updateDeployment(
                tenantId,
                id,
                WorkflowModelStatus.PUBLISHED,
                deployed.deploymentId(),
                deployed.processDefinitionId(),
                deployed.version(),
                now);
        if (auditEventRecorder != null && tenantId > 0) {
            String mdcUser = org.slf4j.MDC.get("userId");
            long actorId = (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$"))
                    ? Long.parseLong(mdcUser)
                    : 1L;
            java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
            detail.put("modelKey", model.modelKey());
            detail.put("deploymentId", deployed.deploymentId());
            detail.put("version", deployed.version());
            if (mdcUser == null || !mdcUser.matches("^[1-9][0-9]{0,18}$")) {
                detail.put("actorType", "SYSTEM");
            }
            auditEventRecorder.record(new AuditEvent(
                    tenantId, actorId, "WORKFLOW_MODEL_PUBLISH", "WORKFLOW_MODEL", id,
                    detail, null, now));
        }
        return getModel(tenantId, id);
    }

    public WorkflowModel disableModel(long tenantId, long id) {
        getModel(tenantId, id);
        modelRepository.updateStatus(tenantId, id, WorkflowModelStatus.DISABLED, clock.instant());
        return getModel(tenantId, id);
    }
}
