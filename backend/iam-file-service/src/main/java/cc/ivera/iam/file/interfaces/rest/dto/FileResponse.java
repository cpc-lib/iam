package cc.ivera.iam.file.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;

/**
 * Frozen OpenAPI {@code FileResponse}. {@code fileId} is an identifier
 * (decimal string); {@code version} is a numeric quantity.
 */
public record FileResponse(
        long fileId,
        FileState status,
        FileScanStatus scanStatus,
        @NumericLong long version) {
}
