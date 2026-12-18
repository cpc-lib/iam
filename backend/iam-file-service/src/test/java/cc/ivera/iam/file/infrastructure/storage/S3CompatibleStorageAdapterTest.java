package cc.ivera.iam.file.infrastructure.storage;

import cc.ivera.iam.file.application.exception.FileContentProofException;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import cc.ivera.iam.file.infrastructure.config.FileStorageConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileWorkerProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link S3CompatibleStorageAdapter} and {@link S3PresignerUrlAdapter}
 * targeting RustFS / S3 (DEF-015 / DEF-025 / DEF-064).
 */
class S3CompatibleStorageAdapterTest {

    @Test
    void deletesObjectViaStandardS3Client() {
        S3Client client = Mockito.mock(S3Client.class);
        S3CompatibleStorageAdapter adapter = new S3CompatibleStorageAdapter(client);

        adapter.delete("iam-files", "tenant-1/doc.pdf");

        ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client).deleteObject(captor.capture());
        assertThat(captor.getValue().bucket()).isEqualTo("iam-files");
        assertThat(captor.getValue().key()).isEqualTo("tenant-1/doc.pdf");
    }

    @Test
    void supportsFullS3MultipartCreateCompleteAndAbortLifecycle() {
        S3Client client = Mockito.mock(S3Client.class);
        when(client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CreateMultipartUploadResponse.builder().uploadId("s3-remote-upload-99").build());
        S3CompatibleStorageAdapter adapter = new S3CompatibleStorageAdapter(client);

        assertThat(adapter.supportsRemoteMultipart()).isTrue();
        String uploadId = adapter.createMultipartUpload("iam-files", "1001/2001/archive.zip", "application/zip");
        assertThat(uploadId).isEqualTo("s3-remote-upload-99");

        adapter.completeMultipartUpload(
                "iam-files",
                "1001/2001/archive.zip",
                uploadId,
                List.of(
                        new FileObjectStoragePort.UploadedPart(2, "\"etag-2\""),
                        new FileObjectStoragePort.UploadedPart(1, "\"etag-1\"")));

        ArgumentCaptor<CompleteMultipartUploadRequest> completeCaptor =
                ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
        verify(client).completeMultipartUpload(completeCaptor.capture());
        assertThat(completeCaptor.getValue().key()).isEqualTo("1001/2001/archive.zip");
        assertThat(completeCaptor.getValue().uploadId()).isEqualTo("s3-remote-upload-99");
        assertThat(completeCaptor.getValue().multipartUpload().parts())
                .extracting(p -> p.partNumber())
                .containsExactly(1, 2);

        adapter.abortMultipartUpload("iam-files", "1001/2001/archive.zip", uploadId);
        ArgumentCaptor<AbortMultipartUploadRequest> abortCaptor =
                ArgumentCaptor.forClass(AbortMultipartUploadRequest.class);
        verify(client).abortMultipartUpload(abortCaptor.capture());
        assertThat(abortCaptor.getValue().uploadId()).isEqualTo("s3-remote-upload-99");
    }

    @Test
    void contentProofStreamsAndAcceptsExactSha256AndLength() {
        byte[] content = "hello world".getBytes(StandardCharsets.UTF_8);
        String sha256 = "b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9";

        assertThatCode(() -> S3CompatibleStorageAdapter.verifyContentStream(
                new ByteArrayInputStream(content), sha256, content.length))
                .doesNotThrowAnyException();
    }

    @Test
    void contentProofRejectsForgedHashAndAnyLengthMismatch() {
        byte[] content = "hello world".getBytes(StandardCharsets.UTF_8);
        String correctSha256 = "b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9";

        assertThatThrownBy(() -> S3CompatibleStorageAdapter.verifyContentStream(
                new ByteArrayInputStream(content), "0".repeat(64), content.length))
                .isInstanceOf(FileContentProofException.class)
                .hasMessageContaining("SHA-256");
        assertThatThrownBy(() -> S3CompatibleStorageAdapter.verifyContentStream(
                new ByteArrayInputStream(content), correctSha256, content.length - 1L))
                .isInstanceOf(FileContentProofException.class)
                .hasMessageContaining("size");
        assertThatThrownBy(() -> S3CompatibleStorageAdapter.verifyContentStream(
                new ByteArrayInputStream(content), correctSha256, content.length + 1L))
                .isInstanceOf(FileContentProofException.class)
                .hasMessageContaining("size");
    }

    @Test
    void contentProofFailsClosedWhenRemoteObjectCannotBeRead() {
        S3Client client = Mockito.mock(S3Client.class);
        when(client.getObject(any(GetObjectRequest.class)))
                .thenThrow(new RuntimeException("RustFS connection refused"));
        S3CompatibleStorageAdapter adapter = new S3CompatibleStorageAdapter(client);

        assertThatThrownBy(() -> adapter.verifyContentHash(
                "iam-files", "tenant/object", "0".repeat(64), 11L))
                .isInstanceOf(FileContentProofException.class)
                .hasMessageContaining("unable to verify");
    }

    @Test
    void noopStorageFailsClosedForContentProof() {
        assertThatThrownBy(() -> new LoggingNoopStorageAdapter().verifyContentHash(
                "iam-files", "tenant/object", "0".repeat(64), 11L))
                .isInstanceOf(FileContentProofException.class);
    }

    @Test
    void wrapsRemoteFailuresIntoIllegalStateExceptionForPurgeRetry() {
        S3Client client = Mockito.mock(S3Client.class);
        when(client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(new RuntimeException("RustFS connection refused"));
        S3CompatibleStorageAdapter adapter = new S3CompatibleStorageAdapter(client);

        assertThatThrownBy(() -> adapter.delete("iam-files", "tenant-1/doc.pdf"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("remote S3/RustFS object delete failed");
    }

    @Test
    void configurationWiresRustfsAndRejectsMissingCredentialsFailClosed() {
        FileStorageConfiguration config = new FileStorageConfiguration();
        FileWorkerProperties props = new FileWorkerProperties();
        props.getPurge().setStorage("rustfs");

        assertThatThrownBy(() -> config.fileObjectStoragePort(props))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("iam.file.purge.s3.endpoint");

        props.getPurge().getS3().setEndpoint("http://localhost:9000");
        props.getPurge().getS3().setAccessKey("rustfsadmin");
        props.getPurge().getS3().setSecretKey("rustfsadmin");
        FileObjectStoragePort port = config.fileObjectStoragePort(props);
        assertThat(port).isInstanceOf(S3CompatibleStorageAdapter.class);
        ((S3CompatibleStorageAdapter) port).close();
    }

    @Test
    void presignerIssuesRealSigV4UrlsTargetingSameObjectKeyForUploadsAndDownloads() {
        FileStorageConfiguration config = new FileStorageConfiguration();
        FileWorkerProperties props = new FileWorkerProperties();
        props.getPurge().setStorage("rustfs");
        props.getPurge().getS3().setEndpoint("http://rustfs.internal:9000");
        props.getPurge().getS3().setRegion("us-east-1");
        props.getPurge().getS3().setAccessKey("rustfsadmin");
        props.getPurge().getS3().setSecretKey("rustfsadmin");
        props.getPurge().getS3().setPathStyleAccess(true);

        ObjectUrlSignerPort signer = config.objectUrlSignerPort(props, "https://files.example.com");
        assertThat(signer).isInstanceOf(S3PresignerUrlAdapter.class);
        try (S3PresignerUrlAdapter presigner = (S3PresignerUrlAdapter) signer) {
            // Multipart part upload targets exact objectKey with S3 uploadId + partNumber
            String partUrl = presigner.signPartUploadUrl(
                    "iam-files", "1001/2001/report.pdf", "s3-remote-upload-99", 2001L, 1, Duration.ofMinutes(15));
            assertThat(partUrl)
                    .startsWith("https://files.example.com/iam-files/1001/2001/report.pdf?")
                    .contains("partNumber=1")
                    .contains("uploadId=s3-remote-upload-99")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=")
                    .contains("X-Amz-Expires=900");

            // Single-part small-file upload targets exact objectKey (matches GET download 1:1)
            String singlePutUrl = presigner.signPartUploadUrl(
                    "iam-files", "1001/2001/report.pdf", null, 2001L, 1, Duration.ofMinutes(15));
            assertThat(singlePutUrl)
                    .startsWith("https://files.example.com/iam-files/1001/2001/report.pdf?")
                    .doesNotContain(".part-1")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=");

            String getUrl = presigner.signObjectDownloadUrl(
                    "iam-files", "1001/2001/report.pdf", 3001L, 4001L, FileAccessMode.PROXY, Duration.ofMinutes(5));
            assertThat(getUrl)
                    .startsWith("https://files.example.com/iam-files/1001/2001/report.pdf?")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=")
                    .contains("X-Amz-Expires=300");
        }
    }

    @Test
    void objectUrlSignerFallsBackToStaticAdapterInNoopModeAndFailsClosedOnMissingCredentials() {
        FileStorageConfiguration config = new FileStorageConfiguration();
        FileWorkerProperties noopProps = new FileWorkerProperties();
        noopProps.getPurge().setStorage("noop");
        ObjectUrlSignerPort noopSigner = config.objectUrlSignerPort(noopProps, "https://storage.local");
        assertThat(noopSigner).isInstanceOf(StaticObjectUrlSignerAdapter.class);
        assertThat(noopSigner.signPartUploadUrl("b", "k", 99L, 2, Duration.ofMinutes(15)))
                .isEqualTo("https://storage.local/upload/99/2?token=99-2");

        FileWorkerProperties brokenProps = new FileWorkerProperties();
        brokenProps.getPurge().setStorage("rustfs");
        brokenProps.getPurge().getS3().setEndpoint("http://localhost:9000");
        assertThatThrownBy(() -> config.objectUrlSignerPort(brokenProps, "https://storage.local"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("access-key");
    }
}
