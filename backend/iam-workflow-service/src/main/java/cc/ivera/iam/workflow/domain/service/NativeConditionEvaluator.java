package cc.ivera.iam.workflow.domain.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-domain Fail-Closed evaluator for whitelisted BPMN gateway condition expressions.
 * Supports ||, &&, and comparisons (==, !=, >, >=, <, <=) over flat process variables.
 */
public final class NativeConditionEvaluator {

    private static final Pattern WRAPPER = Pattern.compile("^\\s*[$#]\\{(.+)}\\s*$");
    private static final Pattern COMPARISON = Pattern.compile(
            "^\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*(==|!=|>=|<=|>|<|eq|ne|ge|le|gt|lt)\\s*(.+?)\\s*$");

    public boolean evaluate(String expression, Map<String, Object> variables) {
        if (expression == null || expression.isBlank()) {
            return true;
        }
        Matcher m = WRAPPER.matcher(expression.trim());
        if (!m.matches()) {
            return false;
        }
        String inner = m.group(1).trim();
        return evalOr(inner, variables);
    }

    private boolean evalOr(String expr, Map<String, Object> vars) {
        String[] orParts = expr.split("\\|\\||\\s+or\\s+");
        for (String part : orParts) {
            if (evalAnd(part.trim(), vars)) {
                return true;
            }
        }
        return false;
    }

    private boolean evalAnd(String expr, Map<String, Object> vars) {
        String[] andParts = expr.split("&&|\\s+and\\s+");
        for (String part : andParts) {
            if (!evalAtom(part.trim(), vars)) {
                return false;
            }
        }
        return true;
    }

    private boolean evalAtom(String atom, Map<String, Object> vars) {
        String cleaned = stripOuterParens(atom);
        if ("true".equalsIgnoreCase(cleaned)) {
            return true;
        }
        if ("false".equalsIgnoreCase(cleaned)) {
            return false;
        }
        Matcher cmp = COMPARISON.matcher(cleaned);
        if (!cmp.matches()) {
            // Standalone boolean variable check
            Object direct = vars.get(cleaned);
            return Boolean.TRUE.equals(direct);
        }
        String varName = cmp.group(1);
        String op = normalizeOp(cmp.group(2));
        String literalRaw = cmp.group(3).trim();

        Object actual = vars.get(varName);
        if ("null".equals(literalRaw)) {
            return switch (op) {
                case "==" -> actual == null;
                case "!=" -> actual != null;
                default -> false;
            };
        }
        if (actual == null) {
            return false;
        }

        // String literal comparison
        if ((literalRaw.startsWith("'") && literalRaw.endsWith("'"))
                || (literalRaw.startsWith("\"") && literalRaw.endsWith("\""))) {
            String expectedStr = literalRaw.substring(1, literalRaw.length() - 1);
            String actualStr = String.valueOf(actual);
            return switch (op) {
                case "==" -> actualStr.equals(expectedStr);
                case "!=" -> !actualStr.equals(expectedStr);
                default -> false;
            };
        }

        // Boolean literal comparison
        if ("true".equalsIgnoreCase(literalRaw) || "false".equalsIgnoreCase(literalRaw)) {
            boolean expectedBool = Boolean.parseBoolean(literalRaw);
            boolean actualBool = actual instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(actual));
            return switch (op) {
                case "==" -> actualBool == expectedBool;
                case "!=" -> actualBool != expectedBool;
                default -> false;
            };
        }

        // Numeric comparison (BigDecimal preserves full 64-bit Snowflake ID precision, DEF-120)
        try {
            java.math.BigDecimal actualNum = toBigDecimal(actual);
            java.math.BigDecimal expectedNum = new java.math.BigDecimal(literalRaw.trim());
            int comparison = actualNum.compareTo(expectedNum);
            return switch (op) {
                case "==" -> comparison == 0;
                case "!=" -> comparison != 0;
                case ">" -> comparison > 0;
                case ">=" -> comparison >= 0;
                case "<" -> comparison < 0;
                case "<=" -> comparison <= 0;
                default -> false;
            };
        } catch (NumberFormatException ex) {
            // Fail-Closed
            return false;
        }
    }

    private static java.math.BigDecimal toBigDecimal(Object actual) {
        if (actual instanceof java.math.BigDecimal bd) {
            return bd;
        }
        if (actual instanceof Long l) {
            return java.math.BigDecimal.valueOf(l);
        }
        if (actual instanceof Integer i) {
            return java.math.BigDecimal.valueOf(i);
        }
        return new java.math.BigDecimal(String.valueOf(actual).trim());
    }

    private static String stripOuterParens(String s) {
        String cur = s.trim();
        while (cur.startsWith("(") && cur.endsWith(")")) {
            cur = cur.substring(1, cur.length() - 1).trim();
        }
        return cur;
    }

    private static String normalizeOp(String op) {
        return switch (op) {
            case "eq" -> "==";
            case "ne" -> "!=";
            case "gt" -> ">";
            case "ge" -> ">=";
            case "lt" -> "<";
            case "le" -> "<=";
            default -> op;
        };
    }
}
