package cc.ivera.iam.authorization.domain.service;

import java.util.ArrayList;
import java.util.List;

/**
 * Tokenizer of the bounded Condition DSL. Enforces character level bounds (expression length, token count,
 * parenthesis depth) and reports failures through {@link LexResult#valid()} without throwing.
 */
final class ConditionDslLexer {

    private ConditionDslLexer() {
    }

    enum TokenType {
        IDENT,
        STRING,
        NUMBER,
        BOOLEAN,
        AND,
        OR,
        NOT,
        EQ,
        NEQ,
        GT,
        GTE,
        LT,
        LTE,
        IN,
        CONTAINS,
        LPAREN,
        RPAREN,
        LBRACKET,
        RBRACKET,
        COMMA
    }

    record Token(TokenType type, String text) {
    }

    record LexResult(List<Token> tokens, int tokenCount, int maxParenDepth, boolean valid) {

        static LexResult failure(int tokenCount, int maxParenDepth) {
            return new LexResult(List.of(), tokenCount, maxParenDepth, false);
        }
    }

    static LexResult lex(String expression) {
        List<Token> tokens = new ArrayList<>();
        int parenDepth = 0;
        int maxParenDepth = 0;
        int i = 0;
        int n = expression.length();
        while (i < n) {
            char c = expression.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (tokens.size() >= ConditionDslEvaluator.MAX_TOKENS) {
                return LexResult.failure(tokens.size() + 1, maxParenDepth);
            }
            if (c == '(') {
                parenDepth++;
                if (parenDepth > maxParenDepth) {
                    maxParenDepth = parenDepth;
                }
                if (parenDepth > ConditionDslEvaluator.MAX_AST_DEPTH) {
                    return LexResult.failure(tokens.size() + 1, parenDepth);
                }
                tokens.add(new Token(TokenType.LPAREN, "("));
                i++;
            } else if (c == ')') {
                parenDepth--;
                if (parenDepth < 0) {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
                tokens.add(new Token(TokenType.RPAREN, ")"));
                i++;
            } else if (c == '[') {
                tokens.add(new Token(TokenType.LBRACKET, "["));
                i++;
            } else if (c == ']') {
                tokens.add(new Token(TokenType.RBRACKET, "]"));
                i++;
            } else if (c == ',') {
                tokens.add(new Token(TokenType.COMMA, ","));
                i++;
            } else if (c == '&') {
                if (i + 1 < n && expression.charAt(i + 1) == '&') {
                    tokens.add(new Token(TokenType.AND, "&&"));
                    i += 2;
                } else {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
            } else if (c == '|') {
                if (i + 1 < n && expression.charAt(i + 1) == '|') {
                    tokens.add(new Token(TokenType.OR, "||"));
                    i += 2;
                } else {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
            } else if (c == '!') {
                if (i + 1 < n && expression.charAt(i + 1) == '=') {
                    tokens.add(new Token(TokenType.NEQ, "!="));
                    i += 2;
                } else {
                    tokens.add(new Token(TokenType.NOT, "!"));
                    i++;
                }
            } else if (c == '=') {
                if (i + 1 < n && expression.charAt(i + 1) == '=') {
                    tokens.add(new Token(TokenType.EQ, "=="));
                    i += 2;
                } else {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
            } else if (c == '>') {
                if (i + 1 < n && expression.charAt(i + 1) == '=') {
                    tokens.add(new Token(TokenType.GTE, ">="));
                    i += 2;
                } else {
                    tokens.add(new Token(TokenType.GT, ">"));
                    i++;
                }
            } else if (c == '<') {
                if (i + 1 < n && expression.charAt(i + 1) == '=') {
                    tokens.add(new Token(TokenType.LTE, "<="));
                    i += 2;
                } else {
                    tokens.add(new Token(TokenType.LT, "<"));
                    i++;
                }
            } else if (c == '\'' || c == '"') {
                char quote = c;
                i++;
                StringBuilder sb = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char ch = expression.charAt(i);
                    if (ch == '\\' && i + 1 < n) {
                        sb.append(expression.charAt(i + 1));
                        i += 2;
                    } else if (ch == quote) {
                        closed = true;
                        i++;
                        break;
                    } else {
                        sb.append(ch);
                        i++;
                    }
                }
                if (!closed) {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
                tokens.add(new Token(TokenType.STRING, sb.toString()));
            } else if (Character.isDigit(c) || (c == '-' && i + 1 < n && Character.isDigit(expression.charAt(i + 1)))) {
                int start = i;
                if (c == '-') {
                    i++;
                }
                boolean hasDot = false;
                while (i < n) {
                    char ch = expression.charAt(i);
                    if (Character.isDigit(ch)) {
                        i++;
                    } else if (ch == '.' && !hasDot) {
                        hasDot = true;
                        i++;
                    } else {
                        break;
                    }
                }
                String numStr = expression.substring(start, i);
                if (numStr.endsWith(".")) {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
                tokens.add(new Token(TokenType.NUMBER, numStr));
            } else if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n) {
                    char ch = expression.charAt(i);
                    if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '-') {
                        i++;
                    } else {
                        break;
                    }
                }
                String word = expression.substring(start, i);
                if (word.startsWith(".") || word.endsWith(".") || word.contains("..")) {
                    return LexResult.failure(tokens.size() + 1, maxParenDepth);
                }
                if ("AND".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.AND, word));
                } else if ("OR".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.OR, word));
                } else if ("NOT".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.NOT, word));
                } else if ("IN".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.IN, word));
                } else if ("CONTAINS".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.CONTAINS, word));
                } else if ("true".equalsIgnoreCase(word) || "false".equalsIgnoreCase(word)) {
                    tokens.add(new Token(TokenType.BOOLEAN, word.toLowerCase()));
                } else {
                    tokens.add(new Token(TokenType.IDENT, word));
                }
            } else {
                return LexResult.failure(tokens.size() + 1, maxParenDepth);
            }
        }
        if (parenDepth != 0 || tokens.isEmpty() || tokens.size() > ConditionDslEvaluator.MAX_TOKENS) {
            return LexResult.failure(tokens.size(), maxParenDepth);
        }
        return new LexResult(List.copyOf(tokens), tokens.size(), maxParenDepth, true);
    }
}
