package com.enterprise.iam.workflow.domain.service;

import com.enterprise.iam.workflow.domain.model.ApprovalMode;

/**
 * Pure-domain decision evaluator for OR_SIGN, AND_SIGN, QUORUM_COUNT, and QUORUM_PERCENT nodes.
 */
public final class CountersignDecisionEvaluator {

    public Outcome evaluate(
            ApprovalMode mode,
            int threshold,
            int totalInstances,
            int approvedCount,
            int rejectedCount) {
        if (totalInstances <= 0) {
            return Outcome.REJECTED;
        }
        int remaining = Math.max(0, totalInstances - approvedCount - rejectedCount);
        ApprovalMode effectiveMode = mode == null ? ApprovalMode.OR_SIGN : mode;

        return switch (effectiveMode) {
            case OR_SIGN -> {
                if (approvedCount >= 1) {
                    yield Outcome.APPROVED;
                }
                if (rejectedCount >= 1) {
                    yield Outcome.REJECTED;
                }
                yield Outcome.PENDING;
            }
            case AND_SIGN -> {
                if (rejectedCount >= 1) {
                    yield Outcome.REJECTED;
                }
                if (approvedCount >= totalInstances) {
                    yield Outcome.APPROVED;
                }
                yield Outcome.PENDING;
            }
            case QUORUM_COUNT -> {
                int required = Math.max(1, Math.min(threshold, totalInstances));
                if (approvedCount >= required) {
                    yield Outcome.APPROVED;
                }
                if (approvedCount + remaining < required) {
                    yield Outcome.REJECTED;
                }
                yield Outcome.PENDING;
            }
            case QUORUM_PERCENT -> {
                int requiredPercent = Math.max(1, Math.min(threshold, 100));
                if (approvedCount * 100 >= totalInstances * requiredPercent) {
                    yield Outcome.APPROVED;
                }
                if ((approvedCount + remaining) * 100 < totalInstances * requiredPercent) {
                    yield Outcome.REJECTED;
                }
                yield Outcome.PENDING;
            }
        };
    }

    public enum Outcome {
        PENDING,
        APPROVED,
        REJECTED
    }
}
