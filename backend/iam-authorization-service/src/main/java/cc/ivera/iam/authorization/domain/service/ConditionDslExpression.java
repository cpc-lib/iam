package cc.ivera.iam.authorization.domain.service;

import java.util.Map;

/**
 * Immutable expression tree node produced by {@link ConditionDslParser} and evaluated against a flat
 * or nested attribute map. Implementations never mutate state and never throw checked exceptions.
 */
interface ConditionDslExpression {

    boolean eval(Map<String, Object> attributes);

    /**
     * Operand of a comparison clause, resolved lazily per evaluation.
     */
    interface Operand {

        Object resolve(Map<String, Object> attributes);
    }

    record LiteralOperand(Object value) implements Operand {

        @Override
        public Object resolve(Map<String, Object> attributes) {
            return value;
        }
    }

    record AttributeOperand(String path) implements Operand {

        @Override
        public Object resolve(Map<String, Object> attributes) {
            return ConditionDslValues.resolveAttribute(attributes, path);
        }
    }
}
