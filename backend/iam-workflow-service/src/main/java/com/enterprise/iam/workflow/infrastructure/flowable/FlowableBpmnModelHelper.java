package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.domain.model.ApprovalMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.AssigneeStrategy;
import com.enterprise.iam.workflow.domain.model.EmptyAssigneePolicy;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionAttribute;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.UserTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class FlowableBpmnModelHelper {

    public static final String IAM_NAMESPACE = "http://enterprise-iam.com/schema/bpmn";

    private FlowableBpmnModelHelper() {
    }

    public static ApprovalNodeExtension extractNodeExtension(BpmnModel model, String activityId) {
        if (model == null || activityId == null) {
            return ApprovalNodeExtension.defaultFor(activityId, activityId);
        }
        FlowElement element = model.getFlowElement(activityId);
        if (element == null) {
            return ApprovalNodeExtension.defaultFor(activityId, activityId);
        }
        return extractFromElement(element);
    }

    public static List<ApprovalNodeExtension> extractAllApprovalNodes(BpmnModel model) {
        if (model == null) {
            return List.of();
        }
        List<ApprovalNodeExtension> nodes = new ArrayList<>();
        for (Process process : model.getProcesses()) {
            for (FlowElement el : process.getFlowElements()) {
                if (el instanceof UserTask || (el instanceof ServiceTask && "CC".equalsIgnoreCase(getAttr(el, "nodeType")))) {
                    nodes.add(extractFromElement(el));
                }
            }
        }
        return nodes;
    }

    public static String findApplicantReviseActivityId(BpmnModel model) {
        if (model == null) {
            return null;
        }
        for (Process process : model.getProcesses()) {
            for (FlowElement el : process.getFlowElements()) {
                if (el instanceof UserTask && "APPLICANT_REVISE".equalsIgnoreCase(getAttr(el, "nodeType"))) {
                    return el.getId();
                }
            }
        }
        return null;
    }

    public static ApprovalNodeExtension extractFromElement(FlowElement element) {
        String id = element.getId();
        String name = element.getName() == null || element.getName().isBlank() ? id : element.getName();
        String nodeType = getAttrOrDefault(element, "nodeType",
                element instanceof ServiceTask ? "CC" : "APPROVAL");
        ApprovalMode mode = parseEnum(ApprovalMode.class, getAttr(element, "approvalMode"), ApprovalMode.OR_SIGN);
        int threshold = parseInt(getAttr(element, "quorumThreshold"), 1);
        AssigneeStrategy strategy = parseEnum(
                AssigneeStrategy.class, getAttr(element, "assigneeStrategy"), AssigneeStrategy.SPECIFIC_USERS);
        String assigneeConfig = getAttr(element, "assigneeConfig");
        EmptyAssigneePolicy emptyPolicy = parseEnum(
                EmptyAssigneePolicy.class, getAttr(element, "emptyAssigneePolicy"), EmptyAssigneePolicy.BLOCK);
        String fallbackConfig = getAttr(element, "fallbackConfig");
        boolean allowReturn = parseBool(getAttr(element, "allowReturn"), true);
        boolean allowTransfer = parseBool(getAttr(element, "allowTransfer"), true);
        boolean allowAddSign = parseBool(getAttr(element, "allowAddSign"), true);
        String ccConfig = getAttr(element, "ccConfig");

        return new ApprovalNodeExtension(
                id,
                name,
                nodeType,
                mode,
                threshold,
                strategy,
                assigneeConfig,
                emptyPolicy,
                fallbackConfig,
                allowReturn,
                allowTransfer,
                allowAddSign,
                ccConfig);
    }

    public static String getAttr(BaseElement element, String localName) {
        if (element == null || localName == null) {
            return null;
        }
        Map<String, List<ExtensionAttribute>> attrs = element.getAttributes();
        if (attrs != null) {
            List<ExtensionAttribute> list = attrs.get(localName);
            if (list != null && !list.isEmpty()) {
                String val = list.get(0).getValue();
                if (val != null && !val.isBlank()) {
                    return val.trim();
                }
            }
            for (List<ExtensionAttribute> candidates : attrs.values()) {
                for (ExtensionAttribute attr : candidates) {
                    if (localName.equals(attr.getName()) && attr.getValue() != null && !attr.getValue().isBlank()) {
                        return attr.getValue().trim();
                    }
                }
            }
        }
        Map<String, List<ExtensionElement>> extEls = element.getExtensionElements();
        if (extEls != null) {
            List<ExtensionElement> props = extEls.get("properties");
            if (props != null) {
                for (ExtensionElement container : props) {
                    List<ExtensionElement> children = container.getChildElements().get("property");
                    if (children != null) {
                        for (ExtensionElement child : children) {
                            if (localName.equals(child.getAttributeValue(null, "name"))) {
                                String val = child.getAttributeValue(null, "value");
                                if (val != null && !val.isBlank()) {
                                    return val.trim();
                                }
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String getAttrOrDefault(BaseElement element, String localName, String defaultValue) {
        String val = getAttr(element, localName);
        return (val == null || val.isBlank()) ? defaultValue : val;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static boolean parseBool(String raw, boolean fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(raw.trim());
    }
}
