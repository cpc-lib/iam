package cc.ivera.iam.authorization.domain.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Recursive descent parser of the bounded Condition DSL. Produces an immutable
 * {@link ConditionDslExpression} tree plus the observed token count and AST depth, or a fail-closed
 * invalid result. Never throws to the caller.
 */
final class ConditionDslParser {

    private ConditionDslParser() {
    }

    record ParsedAst(boolean valid, ConditionDslExpression root, int tokenCount, int depth, String detail) {
    }

    private static final class DslParseException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    static ParsedAst parse(String expression) {
        if (expression == null || expression.isBlank()) {
            return new ParsedAst(false, null, 0, 0, ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
        }
        if (expression.length() > ConditionDslEvaluator.MAX_EXPRESSION_LENGTH) {
            return new ParsedAst(false, null, 0, 0, ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
        }
        ConditionDslLexer.LexResult lexed = ConditionDslLexer.lex(expression);
        if (!lexed.valid()) {
            return new ParsedAst(
                    false, null, lexed.tokenCount(), lexed.maxParenDepth(), ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
        }
        List<ConditionDslLexer.Token> tokens = lexed.tokens();
        Parser parser = new Parser(tokens);
        try {
            ConditionDslExpression root = parser.parseOr(1);
            if (!parser.isAtEnd()) {
                return new ParsedAst(
                        false, null, tokens.size(), parser.maxDepth, ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
            }
            int effectiveDepth = Math.max(lexed.maxParenDepth(), parser.maxDepth);
            if (effectiveDepth > ConditionDslEvaluator.MAX_AST_DEPTH) {
                return new ParsedAst(
                        false, null, tokens.size(), effectiveDepth, ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
            }
            return new ParsedAst(true, root, tokens.size(), effectiveDepth, "VALID");
        } catch (DslParseException ex) {
            return new ParsedAst(
                    false,
                    null,
                    tokens.size(),
                    Math.max(lexed.maxParenDepth(), parser.maxDepth),
                    ConditionDslEvaluator.INVALID_SYNTAX_OR_BOUNDS);
        }
    }

    private static final class Parser {

        private final List<ConditionDslLexer.Token> tokens;
        private int pos = 0;
        private int maxDepth = 1;

        private Parser(List<ConditionDslLexer.Token> tokens) {
            this.tokens = tokens;
        }

        private void recordDepth(int depth) {
            if (depth > maxDepth) {
                maxDepth = depth;
            }
            if (depth > ConditionDslEvaluator.MAX_AST_DEPTH) {
                throw new DslParseException();
            }
        }

        private boolean isAtEnd() {
            return pos >= tokens.size();
        }

        private ConditionDslLexer.Token peek() {
            return tokens.get(pos);
        }

        private ConditionDslLexer.Token advance() {
            return tokens.get(pos++);
        }

        private ConditionDslExpression parseOr(int depth) {
            recordDepth(depth);
            ConditionDslExpression left = parseAnd(depth);
            while (!isAtEnd() && peek().type() == ConditionDslLexer.TokenType.OR) {
                advance();
                recordDepth(depth + 1);
                ConditionDslExpression right = parseAnd(depth + 1);
                ConditionDslExpression prev = left;
                left = attrs -> prev.eval(attrs) || right.eval(attrs);
            }
            return left;
        }

        private ConditionDslExpression parseAnd(int depth) {
            recordDepth(depth);
            ConditionDslExpression left = parseUnary(depth);
            while (!isAtEnd() && peek().type() == ConditionDslLexer.TokenType.AND) {
                advance();
                recordDepth(depth + 1);
                ConditionDslExpression right = parseUnary(depth + 1);
                ConditionDslExpression prev = left;
                left = attrs -> prev.eval(attrs) && right.eval(attrs);
            }
            return left;
        }

        private ConditionDslExpression parseUnary(int depth) {
            recordDepth(depth);
            if (!isAtEnd() && peek().type() == ConditionDslLexer.TokenType.NOT) {
                advance();
                ConditionDslExpression inner = parseUnary(depth + 1);
                return attrs -> !inner.eval(attrs);
            }
            if (!isAtEnd() && peek().type() == ConditionDslLexer.TokenType.LPAREN) {
                advance();
                ConditionDslExpression inner = parseOr(depth + 1);
                if (isAtEnd() || peek().type() != ConditionDslLexer.TokenType.RPAREN) {
                    throw new DslParseException();
                }
                advance();
                return inner;
            }
            return parseClause(depth);
        }

        private ConditionDslExpression parseClause(int depth) {
            recordDepth(depth);
            if (isAtEnd()) {
                throw new DslParseException();
            }
            ConditionDslExpression.Operand left = parseOperand();
            if (isAtEnd()) {
                if (left instanceof ConditionDslExpression.LiteralOperand lit && lit.value() instanceof Boolean boolVal) {
                    return attrs -> boolVal;
                }
                if (left instanceof ConditionDslExpression.AttributeOperand attrOp) {
                    return attrs -> Boolean.TRUE.equals(attrOp.resolve(attrs));
                }
                throw new DslParseException();
            }
            ConditionDslLexer.TokenType nextType = peek().type();
            if (nextType == ConditionDslLexer.TokenType.AND
                    || nextType == ConditionDslLexer.TokenType.OR
                    || nextType == ConditionDslLexer.TokenType.RPAREN) {
                if (left instanceof ConditionDslExpression.LiteralOperand lit && lit.value() instanceof Boolean boolVal) {
                    return attrs -> boolVal;
                }
                if (left instanceof ConditionDslExpression.AttributeOperand attrOp) {
                    return attrs -> Boolean.TRUE.equals(attrOp.resolve(attrs));
                }
                throw new DslParseException();
            }
            ConditionDslLexer.Token op = advance();
            return switch (op.type()) {
                case EQ, NEQ, GT, GTE, LT, LTE, CONTAINS -> {
                    ConditionDslExpression.Operand right = parseOperand();
                    yield attrs -> ConditionDslValues.evaluateComparison(
                            op.type(), left.resolve(attrs), right.resolve(attrs));
                }
                case IN -> {
                    List<ConditionDslExpression.Operand> elements = parseListOperands();
                    yield attrs -> ConditionDslValues.evaluateIn(left.resolve(attrs), elements, attrs);
                }
                default -> throw new DslParseException();
            };
        }

        private ConditionDslExpression.Operand parseOperand() {
            if (isAtEnd()) {
                throw new DslParseException();
            }
            ConditionDslLexer.Token token = advance();
            return switch (token.type()) {
                case IDENT -> new ConditionDslExpression.AttributeOperand(token.text());
                case STRING -> new ConditionDslExpression.LiteralOperand(token.text());
                case NUMBER -> new ConditionDslExpression.LiteralOperand(new BigDecimal(token.text()));
                case BOOLEAN -> new ConditionDslExpression.LiteralOperand(Boolean.parseBoolean(token.text()));
                default -> throw new DslParseException();
            };
        }

        private List<ConditionDslExpression.Operand> parseListOperands() {
            if (isAtEnd() || advance().type() != ConditionDslLexer.TokenType.LBRACKET) {
                throw new DslParseException();
            }
            List<ConditionDslExpression.Operand> items = new ArrayList<>();
            if (!isAtEnd() && peek().type() == ConditionDslLexer.TokenType.RBRACKET) {
                advance();
                return items;
            }
            while (true) {
                items.add(parseOperand());
                if (isAtEnd()) {
                    throw new DslParseException();
                }
                ConditionDslLexer.Token sep = advance();
                if (sep.type() == ConditionDslLexer.TokenType.RBRACKET) {
                    break;
                }
                if (sep.type() != ConditionDslLexer.TokenType.COMMA) {
                    throw new DslParseException();
                }
            }
            return List.copyOf(items);
        }
    }
}
