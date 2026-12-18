package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.FileUploadPart;
import cc.ivera.iam.file.domain.model.UploadPartStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FileUploadPartRepository {

    void upsertUploaded(long id, long tenantId, long uploadSessionId, int partNumber, long partSize,
                        String partSha256Hex, String storageEtag, UploadPartStatus status, Instant uploadedAt);

    List<FileUploadPart> findBySession(long tenantId, long uploadSessionId);

    Optional<FileUploadPart> findBySessionAndPartNumber(long tenantId, long uploadSessionId, int partNumber);
}
