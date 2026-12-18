package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * DEF-182 ①: Batch user import use case delegating each row to {@link CreateUserUseCase}
 * so tenant hard quotas, validation, and audit trails are uniformly enforced while returning
 * an itemized success/failure report.
 */
public class BatchImportUsersUseCase {

    public static final int MAX_BATCH_SIZE = 200;

    private final CreateUserUseCase createUserUseCase;

    public BatchImportUsersUseCase(CreateUserUseCase createUserUseCase) {
        this.createUserUseCase = Objects.requireNonNull(createUserUseCase);
    }

    public BatchImportReport importUsers(
            long tenantId,
            Long operatorId,
            String traceId,
            List<BatchUserRow> rows) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("users list must not be empty");
        }
        if (rows.size() > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("batch size exceeds maximum allowed limit of " + MAX_BATCH_SIZE);
        }

        List<BatchItemResult> results = new ArrayList<>(rows.size());
        int succeeded = 0;
        int failed = 0;

        for (int i = 0; i < rows.size(); i++) {
            BatchUserRow row = rows.get(i);
            int rowNumber = i + 1;
            String identityValue = row == null ? null : row.identityValue();
            try {
                if (row == null || row.displayName() == null || row.displayName().isBlank()
                        || row.identityValue() == null || row.identityValue().isBlank()) {
                    throw new IllegalArgumentException("displayName and identityValue are required");
                }
                IdentityType type = row.identityType() == null ? IdentityType.USERNAME : row.identityType();
                var created = createUserUseCase.create(new CreateUserCommand(
                        tenantId,
                        row.displayName().trim(),
                        type,
                        row.identityValue().trim(),
                        row.initialPassword(),
                        row.departmentId(),
                        row.positionId(),
                        null,
                        normalizeBlank(row.email()),
                        normalizeBlank(row.phone()),
                        traceId,
                        operatorId));
                succeeded++;
                results.add(new BatchItemResult(
                        rowNumber, identityValue, true, created.userId(), null, null));
            } catch (PlatformGovernanceException ex) {
                failed++;
                results.add(new BatchItemResult(
                        rowNumber, identityValue, false, null, ex.errorCode(), ex.getMessage()));
            } catch (UserAssignmentException ex) {
                failed++;
                results.add(new BatchItemResult(
                        rowNumber, identityValue, false, null, ex.errorCode(), ex.getMessage()));
            } catch (Exception ex) {
                failed++;
                results.add(new BatchItemResult(
                        rowNumber, identityValue, false, null, "IAM_BATCH_ROW_FAILED", ex.getMessage()));
            }
        }

        return new BatchImportReport(rows.size(), succeeded, failed, List.copyOf(results));
    }

    private static String normalizeBlank(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    public record BatchUserRow(
            String displayName,
            IdentityType identityType,
            String identityValue,
            String initialPassword,
            String email,
            String phone,
            Long departmentId,
            Long positionId) {
    }

    public record BatchItemResult(
            int rowNumber,
            String identityValue,
            boolean success,
            Long userId,
            String errorCode,
            String errorMessage) {
    }

    public record BatchImportReport(
            int totalCount,
            int succeededCount,
            int failedCount,
            List<BatchItemResult> items) {
    }
}
