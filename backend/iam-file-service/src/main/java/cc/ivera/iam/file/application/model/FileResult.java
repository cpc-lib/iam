package cc.ivera.iam.file.application.model;

import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;

public record FileResult(
        long fileId,
        FileState status,
        FileScanStatus scanStatus,
        long version) {
}
