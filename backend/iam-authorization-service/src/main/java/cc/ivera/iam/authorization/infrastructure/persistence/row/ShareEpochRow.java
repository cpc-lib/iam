package cc.ivera.iam.authorization.infrastructure.persistence.row;

public record ShareEpochRow(long expectedEpoch, long appliedEpoch) {
}
