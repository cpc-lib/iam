package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.service.CountersignDecisionEvaluator;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.delegate.DelegateExecution;

import java.util.Objects;

/**
 * Controlled Spring bean ("iamCountersign") invoked by BPMN multi-instance completionCondition.
 */
public class FlowableCountersignBean {

    private final RepositoryService repositoryService;
    private final CountersignDecisionEvaluator evaluator;

    public FlowableCountersignBean(
            RepositoryService repositoryService,
            CountersignDecisionEvaluator evaluator) {
        this.repositoryService = Objects.requireNonNull(repositoryService);
        this.evaluator = Objects.requireNonNull(evaluator);
    }

    public boolean isCompleted(DelegateExecution execution) {
        String activityId = execution.getCurrentFlowElement() != null
                ? execution.getCurrentFlowElement().getId()
                : execution.getCurrentActivityId();
        int total = toInt(execution.getVariable("nrOfInstances"), 1);

        DelegateExecution rootExecution = execution;
        while (rootExecution.getParent() != null) {
            rootExecution = rootExecution.getParent();
        }
        int approved = toInt(rootExecution.getVariable("approvedCount_" + activityId), 0);
        int rejected = toInt(rootExecution.getVariable("rejectedCount_" + activityId), 0);

        BpmnModel bpmnModel = repositoryService.getBpmnModel(execution.getProcessDefinitionId());
        ApprovalNodeExtension ext = FlowableBpmnModelHelper.extractNodeExtension(bpmnModel, activityId);

        CountersignDecisionEvaluator.Outcome outcome = evaluator.evaluate(
                ext.approvalMode(), ext.quorumThreshold(), total, approved, rejected);

        if (outcome == CountersignDecisionEvaluator.Outcome.APPROVED) {
            rootExecution.setVariable("decision", "APPROVED");
            rootExecution.setVariable("approved", Boolean.TRUE);
            rootExecution.setVariable("rejected", Boolean.FALSE);
            return true;
        }
        if (outcome == CountersignDecisionEvaluator.Outcome.REJECTED) {
            rootExecution.setVariable("decision", "REJECTED");
            rootExecution.setVariable("approved", Boolean.FALSE);
            rootExecution.setVariable("rejected", Boolean.TRUE);
            return true;
        }
        return false;
    }

    private static int toInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
