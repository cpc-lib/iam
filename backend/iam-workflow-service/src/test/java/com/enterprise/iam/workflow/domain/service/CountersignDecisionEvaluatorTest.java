package com.enterprise.iam.workflow.domain.service;

import com.enterprise.iam.workflow.domain.model.ApprovalMode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CountersignDecisionEvaluatorTest {

    private final CountersignDecisionEvaluator evaluator = new CountersignDecisionEvaluator();

    @Test
    void evaluatesOrAndQuorumModesAccurately() {
        // OR_SIGN
        assertThat(evaluator.evaluate(ApprovalMode.OR_SIGN, 1, 3, 1, 0))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.APPROVED);
        assertThat(evaluator.evaluate(ApprovalMode.OR_SIGN, 1, 3, 0, 1))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.REJECTED);

        // AND_SIGN
        assertThat(evaluator.evaluate(ApprovalMode.AND_SIGN, 1, 3, 2, 0))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.PENDING);
        assertThat(evaluator.evaluate(ApprovalMode.AND_SIGN, 1, 3, 3, 0))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.APPROVED);
        assertThat(evaluator.evaluate(ApprovalMode.AND_SIGN, 1, 3, 2, 1))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.REJECTED);

        // QUORUM_COUNT (2 of 3)
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_COUNT, 2, 3, 1, 1))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.PENDING);
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_COUNT, 2, 3, 2, 1))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.APPROVED);
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_COUNT, 2, 3, 0, 2))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.REJECTED);

        // QUORUM_PERCENT (60% of 3 -> needs 2)
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_PERCENT, 60, 3, 1, 0))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.PENDING);
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_PERCENT, 60, 3, 2, 0))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.APPROVED);
        assertThat(evaluator.evaluate(ApprovalMode.QUORUM_PERCENT, 60, 3, 0, 2))
                .isEqualTo(CountersignDecisionEvaluator.Outcome.REJECTED);
    }
}
