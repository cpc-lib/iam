package com.enterprise.iam.workflow.domain.service;

import com.enterprise.iam.workflow.domain.model.ApprovalMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.AssigneeStrategy;
import com.enterprise.iam.workflow.domain.model.EmptyAssigneePolicy;
import com.enterprise.iam.workflow.domain.model.NativeBpmnGraph;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-domain BPMN 2.0 XML parser producing an immutable NativeBpmnGraph without Flowable dependencies.
 */
public final class NativeBpmnGraphParser {

    public NativeBpmnGraph parse(String bpmnXml) {
        if (bpmnXml == null || bpmnXml.isBlank()) {
            throw new IllegalArgumentException("BPMN XML must not be blank");
        }
        Document doc;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(bpmnXml)));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to parse BPMN XML: " + ex.getMessage(), ex);
        }

        NodeList processes = doc.getElementsByTagNameNS("*", "process");
        if (processes.getLength() != 1) {
            throw new IllegalArgumentException("BPMN XML must contain exactly one <process>");
        }
        Element processEl = (Element) processes.item(0);
        String processId = processEl.getAttribute("id");
        String processName = processEl.getAttribute("name");
        if (processName == null || processName.isBlank()) {
            processName = processId;
        }

        Map<String, NativeBpmnGraph.GraphNode> nodes = new LinkedHashMap<>();
        Map<String, List<NativeBpmnGraph.GraphFlow>> outgoing = new LinkedHashMap<>();
        String startActivityId = null;

        NodeList children = processEl.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (!(child instanceof Element el)) {
                continue;
            }
            String tag = el.getLocalName() != null ? el.getLocalName() : el.getNodeName();
            String id = el.getAttribute("id");
            String name = el.getAttribute("name");
            if (name == null || name.isBlank()) {
                name = id;
            }

            switch (tag) {
                case "startEvent" -> {
                    if (startActivityId == null) {
                        startActivityId = id;
                    }
                    nodes.put(id, new NativeBpmnGraph.GraphNode(id, name, NativeBpmnGraph.NodeKind.START, null, null));
                }
                case "endEvent" -> nodes.put(
                        id, new NativeBpmnGraph.GraphNode(id, name, NativeBpmnGraph.NodeKind.END, null, null));
                case "exclusiveGateway", "parallelGateway", "inclusiveGateway" -> nodes.put(
                        id, new NativeBpmnGraph.GraphNode(id, name, NativeBpmnGraph.NodeKind.EXCLUSIVE_GATEWAY, null, null));
                case "userTask" -> {
                    ApprovalNodeExtension ext = extractNodeExtension(el, id, name, "APPROVAL");
                    String rawAssignee = getAttr(el, "assignee");
                    String staticAssignee = (rawAssignee != null && !rawAssignee.contains("${") && !rawAssignee.contains("#{"))
                            ? rawAssignee.trim()
                            : null;
                    int parsedTimeout = parseInt(getAttr(el, "timeoutHours"), 0);
                    Integer timeoutHours = parsedTimeout > 0 ? parsedTimeout : null;
                    String timeoutAction = timeoutHours != null
                            ? getAttrOrDefault(el, "timeoutAction", "REMIND").toUpperCase()
                            : null;
                    nodes.put(id, new NativeBpmnGraph.GraphNode(
                            id, name, NativeBpmnGraph.NodeKind.USER_TASK, staticAssignee, ext, timeoutHours, timeoutAction));
                }
                case "serviceTask" -> {
                    ApprovalNodeExtension ext = extractNodeExtension(el, id, name, "CC");
                    nodes.put(id, new NativeBpmnGraph.GraphNode(
                            id, name, NativeBpmnGraph.NodeKind.CC_TASK, null, ext));
                }
                case "sequenceFlow" -> {
                    String sourceRef = el.getAttribute("sourceRef");
                    String targetRef = el.getAttribute("targetRef");
                    String condExpr = extractConditionExpression(el);
                    NativeBpmnGraph.GraphFlow flow = new NativeBpmnGraph.GraphFlow(id, sourceRef, targetRef, condExpr);
                    outgoing.computeIfAbsent(sourceRef, k -> new ArrayList<>()).add(flow);
                }
                default -> {
                    // ignore non-flow elements
                }
            }
        }

        if (startActivityId == null) {
            throw new IllegalArgumentException("BPMN XML must contain a <startEvent>");
        }

        Map<String, List<NativeBpmnGraph.GraphFlow>> frozenOutgoing = new LinkedHashMap<>();
        outgoing.forEach((k, v) -> frozenOutgoing.put(k, List.copyOf(v)));

        return new NativeBpmnGraph(processId, processName, startActivityId, nodes, frozenOutgoing);
    }

    private static ApprovalNodeExtension extractNodeExtension(Element el, String id, String name, String defaultType) {
        String nodeType = getAttrOrDefault(el, "nodeType", defaultType);
        ApprovalMode mode = parseEnum(ApprovalMode.class, getAttr(el, "approvalMode"), ApprovalMode.OR_SIGN);
        int threshold = parseInt(getAttr(el, "quorumThreshold"), 1);
        AssigneeStrategy strategy = parseEnum(
                AssigneeStrategy.class, getAttr(el, "assigneeStrategy"), AssigneeStrategy.SPECIFIC_USERS);
        String assigneeConfig = getAttr(el, "assigneeConfig");
        EmptyAssigneePolicy emptyPolicy = parseEnum(
                EmptyAssigneePolicy.class, getAttr(el, "emptyAssigneePolicy"), EmptyAssigneePolicy.BLOCK);
        String fallbackConfig = getAttr(el, "fallbackConfig");
        boolean allowReturn = parseBool(getAttr(el, "allowReturn"), true);
        boolean allowTransfer = parseBool(getAttr(el, "allowTransfer"), true);
        boolean allowAddSign = parseBool(getAttr(el, "allowAddSign"), true);
        String ccConfig = getAttr(el, "ccConfig");

        return new ApprovalNodeExtension(
                id, name, nodeType, mode, threshold, strategy, assigneeConfig,
                emptyPolicy, fallbackConfig, allowReturn, allowTransfer, allowAddSign, ccConfig);
    }

    private static String extractConditionExpression(Element flowEl) {
        NodeList list = flowEl.getElementsByTagNameNS("*", "conditionExpression");
        if (list.getLength() == 0) {
            return null;
        }
        String text = list.item(0).getTextContent();
        return (text == null || text.isBlank()) ? null : text.trim();
    }

    private static String getAttr(Element el, String localName) {
        for (int i = 0; i < el.getAttributes().getLength(); i++) {
            Node attr = el.getAttributes().item(i);
            String name = attr.getLocalName() != null ? attr.getLocalName() : attr.getNodeName();
            if (localName.equals(name) || attr.getNodeName().endsWith(":" + localName)) {
                String val = attr.getNodeValue();
                if (val != null && !val.isBlank()) {
                    return val.trim();
                }
            }
        }
        return null;
    }

    private static String getAttrOrDefault(Element el, String localName, String fallback) {
        String v = getAttr(el, localName);
        return (v == null || v.isBlank()) ? fallback : v;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase());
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
