package cc.ivera.iam.authorization.domain.service;

import java.util.Map;

/**
 * V2.0 Safe Bounded Condition DSL Evaluator (DEC-014).
 *
 * <p>Evaluates non-Turing-complete boolean attribute expressions against a request context map.
 * Enforces strict complexity bounds (max length 1024, max AST/parentheses depth 8, max tokens 64)
 * and fails closed ({@code false}) on any syntax error, bounds violation, missing attribute,
 * or type mismatch.
 */
public final class ConditionDslEvaluator {

    public static final int MAX_EXPRESSION_LENGTH = 1024;
    public static final int MAX_AST_DEPTH = 8;
    public static final int MAX_TOKENS = 64;
    public static final String INVALID_SYNTAX_OR_BOUNDS = "INVALID_DSL_SYNTAX_OR_BOUNDS";

    private ConditionDslEvaluator() {
    }

    public record ValidationResult(
            boolean valid,
            int tokenCount,
            int depth,
            String detail) {
    }

    public record EvaluationResult(
            boolean valid,
            boolean matched,
            int tokenCount,
            int depth,
            String detail) {

        public EvaluationResult(boolean valid, boolean matched, String detail) {
            this(valid, matched, 0, 0, detail);
        }
    }

    public static ValidationResult validate(String expression) {
        ConditionDslParser.ParsedAst parsed = ConditionDslParser.parse(expression);
        return new ValidationResult(parsed.valid(), parsed.tokenCount(), parsed.depth(), parsed.detail());
    }

    public static boolean evaluate(String expression, Map<String, Object> attributes) {
        return evaluateDetailed(expression, attributes).matched();
    }

    public static EvaluationResult evaluateDetailed(String expression, Map<String, Object> attributes) {
        ConditionDslParser.ParsedAst parsed = ConditionDslParser.parse(expression);
        if (!parsed.valid() || parsed.root() == null) {
            return new EvaluationResult(false, false, parsed.tokenCount(), parsed.depth(), parsed.detail());
        }
        Map<String, Object> safeAttributes = attributes == null ? Map.of() : attributes;
        try {
            boolean matched = parsed.root().eval(safeAttributes);
            return new EvaluationResult(
                    true,
                    matched,
                    parsed.tokenCount(),
                    parsed.depth(),
                    matched ? "MATCHED" : "NOT_MATCHED");
        } catch (RuntimeException ex) {
            return new EvaluationResult(true, false, parsed.tokenCount(), parsed.depth(), "EVALUATION_FAIL_CLOSED");
        }
    }
}
