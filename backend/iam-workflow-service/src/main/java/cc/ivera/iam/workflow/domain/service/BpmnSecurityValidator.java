package cc.ivera.iam.workflow.domain.service;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-domain BPMN 2.0 XML security & structural validator (Fail-Closed).
 * Blocks XXE, ScriptTask, excessive graph complexity, and arbitrary JUEL/SpEL injection.
 */
public final class BpmnSecurityValidator {

    private static final int MAX_XML_LENGTH = 512 * 1024;
    private static final int MAX_FLOW_NODES = 50;

    private static final Set<String> ALLOWED_CONDITION_VARS = Set.of(
            "requestType",
            "targetId",
            "targetName",
            "durationHours",
            "applicantUserId",
            "applicantDepartmentId",
            "applicantPositionId",
            "riskLevel",
            "approved",
            "rejected",
            "decision",
            "true",
            "false",
            "null",
            "and",
            "or",
            "not",
            "eq",
            "ne",
            "gt",
            "ge",
            "lt",
            "le"
    );

    private static final Set<String> ALLOWED_SYSTEM_EXPRESSIONS = Set.of(
            "${iamAssigneeResolver.resolve(execution)}",
            "${iamCountersign.isCompleted(execution)}",
            "${iamCcDelegate}",
            "${iamTimeoutDelegate}",
            "${nodeAssignee}",
            "${applicantUserId}"
    );

    private static final Set<String> FORBIDDEN_ELEMENT_TAGS = Set.of(
            "scriptTask",
            "executionListener",
            "taskListener",
            "callActivity",
            "businessRuleTask",
            "sendTask",
            "script"
    );

    private static final Set<String> FORBIDDEN_SERVICE_TYPES = Set.of(
            "shell",
            "http",
            "mail",
            "dmn",
            "camel",
            "mule",
            "external-worker"
    );

    private static final Pattern EXPRESSION_WRAPPER = Pattern.compile("^\\s*[$#]\\{(.+)}\\s*$");
    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern FORBIDDEN_EXPR_TOKENS = Pattern.compile(
            "(Runtime|ProcessBuilder|Class\\.forName|getClass|getRuntime|exec\\s*\\(|new\\s+|T\\s*\\(|ScriptEngine|javax\\.|java\\.|org\\.springframework|org\\.flowable)");

    public ValidationResult validate(String bpmnXml) {
        List<String> errors = new ArrayList<>();
        if (bpmnXml == null || bpmnXml.isBlank()) {
            return ValidationResult.invalid(List.of("BPMN XML must not be blank"));
        }
        if (bpmnXml.length() > MAX_XML_LENGTH) {
            return ValidationResult.invalid(List.of("BPMN XML exceeds maximum size of 512KB"));
        }
        String lower = bpmnXml.toLowerCase();
        if (lower.contains("<!doctype") || lower.contains("<!entity")) {
            return ValidationResult.invalid(List.of("DOCTYPE and ENTITY declarations are forbidden (XXE protection)"));
        }

        Document document;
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
            document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(bpmnXml)));
        } catch (Exception ex) {
            return ValidationResult.invalid(List.of("Invalid BPMN XML syntax: " + ex.getMessage()));
        }

        NodeList processes = document.getElementsByTagNameNS("*", "process");
        if (processes.getLength() != 1) {
            errors.add("BPMN must declare exactly one <process> element");
        } else {
            Element process = (Element) processes.item(0);
            String processId = process.getAttribute("id");
            if (processId == null || processId.isBlank()) {
                errors.add("BPMN <process> must declare a non-empty id attribute");
            }
        }

        for (String forbiddenTag : FORBIDDEN_ELEMENT_TAGS) {
            if (document.getElementsByTagNameNS("*", forbiddenTag).getLength() > 0) {
                errors.add("<" + forbiddenTag + "> is strictly forbidden in IAM approval workflows");
            }
        }
        if (document.getElementsByTagNameNS("*", "startEvent").getLength() < 1) {
            errors.add("BPMN must contain at least one <startEvent>");
        }
        if (document.getElementsByTagNameNS("*", "endEvent").getLength() < 1) {
            errors.add("BPMN must contain at least one <endEvent>");
        }

        int nodeCount = countFlowNodes(document);
        if (nodeCount > MAX_FLOW_NODES) {
            errors.add("Flow node count (" + nodeCount + ") exceeds maximum allowed limit (" + MAX_FLOW_NODES + ")");
        }

        NodeList conditions = document.getElementsByTagNameNS("*", "conditionExpression");
        for (int i = 0; i < conditions.getLength(); i++) {
            String expr = conditions.item(i).getTextContent();
            validateConditionExpression(expr, errors);
        }

        NodeList completionConditions = document.getElementsByTagNameNS("*", "completionCondition");
        for (int i = 0; i < completionConditions.getLength(); i++) {
            String expr = completionConditions.item(i).getTextContent();
            if (expr != null && !expr.isBlank() && !ALLOWED_SYSTEM_EXPRESSIONS.contains(expr.trim())) {
                errors.add("Unsupported multi-instance completionCondition: " + expr.trim());
            }
        }

        NodeList allElements = document.getElementsByTagName("*");
        for (int i = 0; i < allElements.getLength(); i++) {
            Node node = allElements.item(i);
            if (node instanceof Element el) {
                String tagName = el.getLocalName() != null ? el.getLocalName() : el.getNodeName();
                for (int a = 0; a < el.getAttributes().getLength(); a++) {
                    Node attr = el.getAttributes().item(a);
                    String attrName = attr.getLocalName() != null ? attr.getLocalName() : attr.getNodeName();
                    String attrVal = attr.getNodeValue();
                    if ("class".equals(attrName) || "expression".equals(attrName)) {
                        errors.add("Arbitrary class/expression attribute is forbidden on <" + tagName + ">");
                    }
                    if ("serviceTask".equals(tagName) && "type".equals(attrName)
                            && attrVal != null && FORBIDDEN_SERVICE_TYPES.contains(attrVal.trim().toLowerCase())) {
                        errors.add("Forbidden serviceTask type: " + attrVal.trim());
                    }
                    if ("delegateExpression".equals(attrName)
                            && attrVal != null && !attrVal.isBlank()
                            && !ALLOWED_SYSTEM_EXPRESSIONS.contains(attrVal.trim())) {
                        errors.add("Disallowed delegateExpression: " + attrVal.trim());
                    }
                    if ("collection".equals(attrName)
                            && attrVal != null && !attrVal.isBlank()
                            && !ALLOWED_SYSTEM_EXPRESSIONS.contains(attrVal.trim())) {
                        errors.add("Disallowed multi-instance collection expression: " + attrVal.trim());
                    }
                    // DEF-120: Strict expression allowlist across ALL attributes (blocks arbitrary JUEL/Spring bean access).
                    if (attrVal != null && (attrVal.contains("${") || attrVal.contains("#{"))) {
                        if (!ALLOWED_SYSTEM_EXPRESSIONS.contains(attrVal.trim())) {
                            errors.add("Disallowed JUEL/EL expression in attribute " + attrName + ": " + attrVal.trim());
                        }
                    }
                }
                if (!"conditionExpression".equals(tagName) && !"completionCondition".equals(tagName)) {
                    Node child = el.getFirstChild();
                    while (child != null) {
                        if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                            String txt = child.getNodeValue();
                            if (txt != null && (txt.contains("${") || txt.contains("#{"))
                                    && !ALLOWED_SYSTEM_EXPRESSIONS.contains(txt.trim())) {
                                errors.add("Disallowed JUEL/EL expression in element <" + tagName + ">");
                            }
                        }
                        child = child.getNextSibling();
                    }
                }
            }
        }

        return errors.isEmpty() ? ValidationResult.ok() : ValidationResult.invalid(errors);
    }

    private void validateConditionExpression(String rawExpr, List<String> errors) {
        if (rawExpr == null || rawExpr.isBlank()) {
            return;
        }
        String trimmed = rawExpr.trim();
        if (trimmed.length() > 512) {
            errors.add("Condition expression exceeds 512 chars");
            return;
        }
        if (FORBIDDEN_EXPR_TOKENS.matcher(trimmed).find()) {
            errors.add("Forbidden token in conditionExpression: " + trimmed);
            return;
        }
        Matcher wrapper = EXPRESSION_WRAPPER.matcher(trimmed);
        if (!wrapper.matches()) {
            errors.add("conditionExpression must be wrapped in ${...}: " + trimmed);
            return;
        }
        String inner = wrapper.group(1);
        if (inner.contains("(") || inner.contains(")") && inner.matches(".*[A-Za-z_]\\s*\\(.*")) {
            errors.add("Method invocation is forbidden in conditionExpression: " + trimmed);
            return;
        }
        if (inner.contains("[") || inner.contains("]") || inner.contains(";")) {
            errors.add("Array access or statement separator is forbidden in conditionExpression: " + trimmed);
            return;
        }
        // Strip single-quoted string literals before checking identifiers
        String withoutStrings = inner.replaceAll("'[^']*'", " ").replaceAll("\"[^\"]*\"", " ");
        Matcher idMatcher = IDENTIFIER_PATTERN.matcher(withoutStrings);
        while (idMatcher.find()) {
            String ident = idMatcher.group();
            if (!ALLOWED_CONDITION_VARS.contains(ident)) {
                errors.add("Disallowed variable '" + ident + "' in conditionExpression: " + trimmed);
            }
        }
    }

    private int countFlowNodes(Document document) {
        String[] nodeTags = {
                "startEvent", "endEvent", "userTask", "serviceTask",
                "exclusiveGateway", "parallelGateway", "inclusiveGateway", "boundaryEvent"
        };
        int total = 0;
        for (String tag : nodeTags) {
            total += document.getElementsByTagNameNS("*", tag).getLength();
        }
        return total;
    }

    public record ValidationResult(boolean valid, List<String> errors) {
        public static ValidationResult ok() {
            return new ValidationResult(true, List.of());
        }

        public static ValidationResult invalid(List<String> errors) {
            return new ValidationResult(false, List.copyOf(errors));
        }
    }
}
