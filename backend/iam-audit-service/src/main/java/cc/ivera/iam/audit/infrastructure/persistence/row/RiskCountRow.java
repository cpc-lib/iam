package cc.ivera.iam.audit.infrastructure.persistence.row;

public record RiskCountRow(
        long denyCount, long highRiskCount) {
}
