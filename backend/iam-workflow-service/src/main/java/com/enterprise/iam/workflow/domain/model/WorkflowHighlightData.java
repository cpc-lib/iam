package com.enterprise.iam.workflow.domain.model;

import java.util.List;

public record WorkflowHighlightData(
        List<String> completedActivityIds,
        List<String> activeActivityIds,
        List<String> rejectedActivityIds,
        List<String> completedFlowIds) {
}
