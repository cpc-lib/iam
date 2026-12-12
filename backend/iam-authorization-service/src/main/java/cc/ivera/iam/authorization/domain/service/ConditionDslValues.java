package cc.ivera.iam.authorization.domain.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Value semantics of the Condition DSL: attribute path resolution, equality/ordering comparison and
 * {@code IN}/{@code CONTAINS} matching. Missing attributes and type mismatches never throw from
 * {@code resolveAttribute}; ordering comparison of incompatible types raises
 * {@link IllegalArgumentException} so the evaluator can fail closed.
 */
final class ConditionDslValues {

    private ConditionDslValues() {
    }

    static Object resolveAttribute(Map<String, Object> attributes, String path) {
        if (attributes == null || attributes.isEmpty()) {
            return null;
        }
        if (attributes.containsKey(path)) {
            return attributes.get(path);
        }
        String[] parts = path.split("\\.");
        Object current = attributes;
        for (int i = 0; i < parts.length; i++) {
            if (!(current instanceof Map<?, ?> map)) {
                current = null;
                break;
            }
            String part = parts[i];
            if (map.containsKey(part)) {
                current = map.get(part);
            } else {
                current = null;
                break;
            }
        }
        if (current != null) {
            return current;
        }
        // Fallback when attributes is a flat context map and expression uses subject.x / resource.x / context.x / env.x
        if (parts.length == 2
                && ("subject".equals(parts[0])
                        || "resource".equals(parts[0])
                        || "context".equals(parts[0])
                        || "env".equals(parts[0]))) {
            return attributes.get(parts[1]);
        }
        return null;
    }

    static boolean evaluateIn(
            Object leftVal,
            List<ConditionDslExpression.Operand> elements,
            Map<String, Object> attrs) {
        if (leftVal == null || elements.isEmpty()) {
            return false;
        }
        for (ConditionDslExpression.Operand operand : elements) {
            Object itemVal = operand.resolve(attrs);
            if (valuesEqual(leftVal, itemVal)) {
                return true;
            }
        }
        return false;
    }

    static boolean evaluateComparison(ConditionDslLexer.TokenType op, Object leftVal, Object rightVal) {
        if (leftVal == null || rightVal == null) {
            return false;
        }
        return switch (op) {
            case EQ -> valuesEqual(leftVal, rightVal);
            case NEQ -> !valuesEqual(leftVal, rightVal);
            case GT -> compareValues(leftVal, rightVal) > 0;
            case GTE -> compareValues(leftVal, rightVal) >= 0;
            case LT -> compareValues(leftVal, rightVal) < 0;
            case LTE -> compareValues(leftVal, rightVal) <= 0;
            case CONTAINS -> evaluateContains(leftVal, rightVal);
            default -> false;
        };
    }

    static boolean valuesEqual(Object left, Object right) {
        if (left == null || right == null) {
            return false;
        }
        BigDecimal leftNum = toBigDecimalOrNull(left);
        BigDecimal rightNum = toBigDecimalOrNull(right);
        if (leftNum != null && rightNum != null) {
            return leftNum.compareTo(rightNum) == 0;
        }
        if (left instanceof Boolean && right instanceof Boolean) {
            return left.equals(right);
        }
        if (left instanceof String && right instanceof String) {
            return left.equals(right);
        }
        return left.equals(right);
    }

    static int compareValues(Object left, Object right) {
        BigDecimal leftNum = toBigDecimalOrNull(left);
        BigDecimal rightNum = toBigDecimalOrNull(right);
        if (leftNum != null && rightNum != null) {
            return leftNum.compareTo(rightNum);
        }
        if (left instanceof String leftStr && right instanceof String rightStr) {
            return leftStr.compareTo(rightStr);
        }
        throw new IllegalArgumentException("Incompatible types for comparison");
    }

    static boolean evaluateContains(Object left, Object right) {
        if (left instanceof Collection<?> col) {
            for (Object item : col) {
                if (valuesEqual(item, right)) {
                    return true;
                }
            }
            return false;
        }
        if (left instanceof String leftStr && right instanceof String rightStr) {
            return leftStr.contains(rightStr);
        }
        return false;
    }

    static BigDecimal toBigDecimalOrNull(Object value) {
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return null;
    }
}
