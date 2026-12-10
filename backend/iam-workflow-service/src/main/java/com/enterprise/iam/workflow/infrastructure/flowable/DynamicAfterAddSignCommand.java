package com.enterprise.iam.workflow.infrastructure.flowable;

import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.GraphicInfo;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.impl.interceptor.Command;
import org.flowable.common.engine.impl.interceptor.CommandContext;
import org.flowable.engine.impl.cmd.AbstractDynamicInjectionCmd;
import org.flowable.engine.impl.dynamic.BaseDynamicSubProcessInjectUtil;
import org.flowable.engine.impl.persistence.entity.DeploymentEntity;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.persistence.entity.ProcessDefinitionEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dynamically injects a serial after-add-sign UserTask immediately after the current UserTask
 * within a running Flowable process instance, preserving all downstream outgoing transitions.
 */
public final class DynamicAfterAddSignCommand extends AbstractDynamicInjectionCmd implements Command<Void> {

    private final String processInstanceId;
    private final String currentActivityId;
    private final String injectedTaskName;
    private final String assigneeUserId;

    public DynamicAfterAddSignCommand(
            String processInstanceId,
            String currentActivityId,
            String injectedTaskName,
            String assigneeUserId) {
        this.processInstanceId = processInstanceId;
        this.currentActivityId = currentActivityId;
        this.injectedTaskName = injectedTaskName;
        this.assigneeUserId = assigneeUserId;
    }

    @Override
    public Void execute(CommandContext commandContext) {
        createDerivedProcessDefinitionForProcessInstance(commandContext, processInstanceId);
        return null;
    }

    @Override
    protected void updateBpmnProcess(
            CommandContext commandContext,
            Process process,
            BpmnModel bpmnModel,
            ProcessDefinitionEntity originalProcessDefinitionEntity,
            DeploymentEntity newDeploymentEntity) {
        FlowElement currentElement = process.getFlowElement(currentActivityId, true);
        if (!(currentElement instanceof UserTask currentUserTask)) {
            throw new IllegalStateException("Current activity is not a UserTask: " + currentActivityId);
        }

        List<SequenceFlow> originalOutgoings = new ArrayList<>(currentUserTask.getOutgoingFlows());
        if (originalOutgoings.isEmpty()) {
            throw new IllegalStateException("Current UserTask has no outgoing sequence flows");
        }

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String newTaskId = "afterAddSign_" + suffix;
        UserTask addedTask = new UserTask();
        addedTask.setId(newTaskId);
        addedTask.setName(injectedTaskName == null || injectedTaskName.isBlank() ? "后加签审批" : injectedTaskName);
        addedTask.setAssignee(assigneeUserId);
        process.addFlowElement(addedTask);

        // Redirect existing outgoing flows to originate from the new after-add-sign task
        List<SequenceFlow> newTaskOutgoings = new ArrayList<>();
        for (SequenceFlow flow : originalOutgoings) {
            flow.setSourceRef(newTaskId);
            flow.setSourceFlowElement(addedTask);
            newTaskOutgoings.add(flow);
        }
        addedTask.setOutgoingFlows(newTaskOutgoings);

        // Create connecting flow from currentUserTask -> addedTask
        SequenceFlow linkFlow = new SequenceFlow(currentUserTask.getId(), newTaskId);
        linkFlow.setId("flow_afterAddSign_" + suffix);
        linkFlow.setSourceFlowElement(currentUserTask);
        linkFlow.setTargetFlowElement(addedTask);
        process.addFlowElement(linkFlow);

        currentUserTask.setOutgoingFlows(List.of(linkFlow));
        addedTask.setIncomingFlows(List.of(linkFlow));

        // Add basic graphic info so bpmn-js viewer can still render if needed
        GraphicInfo currentGraphic = bpmnModel.getGraphicInfo(currentActivityId);
        if (currentGraphic != null) {
            GraphicInfo addedGraphic = new GraphicInfo(
                    currentGraphic.getX() + 140,
                    currentGraphic.getY(),
                    currentGraphic.getHeight(),
                    currentGraphic.getWidth());
            bpmnModel.addGraphicInfo(newTaskId, addedGraphic);
        }

        BaseDynamicSubProcessInjectUtil.processFlowElements(
                commandContext, process, bpmnModel, originalProcessDefinitionEntity, newDeploymentEntity);
    }

    @Override
    protected void updateExecutions(
            CommandContext commandContext,
            ProcessDefinitionEntity processDefinitionEntity,
            ExecutionEntity processInstance,
            List<ExecutionEntity> childExecutions) {
        // Runtime execution processDefinitionId updates are handled by AbstractDynamicInjectionCmd
    }
}
