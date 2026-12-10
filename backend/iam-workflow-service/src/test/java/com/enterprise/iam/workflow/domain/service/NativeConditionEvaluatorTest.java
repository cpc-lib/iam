package com.enterprise.iam.workflow.domain.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NativeConditionEvaluatorTest {

    private final NativeConditionEvaluator evaluator = new NativeConditionEvaluator();

    @Test
    void evaluatesNumericStringBooleanAndCompositeConditions() {
        Map<String, Object> vars = Map.of(
                "durationHours", 240,
                "requestType", "ROLE_ASSIGN",
                "riskLevel", "HIGH",
                "approved", true);

        assertThat(evaluator.evaluate("${durationHours > 168}", vars)).isTrue();
        assertThat(evaluator.evaluate("${durationHours <= 168}", vars)).isFalse();
        assertThat(evaluator.evaluate("${requestType == 'ROLE_ASSIGN' && durationHours >= 240}", vars)).isTrue();
        assertThat(evaluator.evaluate("${riskLevel == 'CRITICAL' || durationHours > 200}", vars)).isTrue();
        assertThat(evaluator.evaluate("${approved == true}", vars)).isTrue();
        assertThat(evaluator.evaluate(null, vars)).isTrue();
    }

    @Test
    void failsClosedOnMissingVariablesOrMalformedExpressions() {
        Map<String, Object> vars = Map.of("durationHours", 24);
        assertThat(evaluator.evaluate("${unknownVar > 10}", vars)).isFalse();
        assertThat(evaluator.evaluate("durationHours > 10", vars)).isFalse();
        assertThat(evaluator.evaluate("${durationHours > notANumber}", vars)).isFalse();
    }
}
