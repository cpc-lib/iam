package com.enterprise.iam.file.infrastructure.storage;

import com.enterprise.iam.file.application.port.out.FileObjectStoragePort;
import com.enterprise.iam.file.application.port.out.ObjectUrlSignerPort;
import com.enterprise.iam.file.domain.model.FileAccessMode;
import com.enterprise.iam.file.infrastructure.config.FileConfiguration;
import com.enterprise.iam.file.infrastructure.config.FileWorkerProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link S3CompatibleStorageAdapter} targeting RustFS / S3 (DEF-015).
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
        FileConfiguration config = new FileConfiguration();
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
    void presignerIssuesRealSigV4UrlsForRustfsUploadsAndDownloads() {
        FileConfiguration config = new FileConfiguration();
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
            String putUrl = presigner.signPartUploadUrl(
                    "iam-files", "1001/2001/report.pdf", 2001L, 1, Duration.ofMinutes(15));
            assertThat(putUrl)
                    .startsWith("https://files.example.com/iam-files/1001/2001/report.pdf.part-1")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=")
                    .contains("X-Amz-Expires=900");

            String getUrl = presigner.signObjectDownloadUrl(
                    "iam-files", "1001/2001/report.pdf", 3001L, 4001L, FileAccessMode.PROXY, Duration.ofMinutes(5));
            assertThat(getUrl)
                    .startsWith("https://files.example.com/iam-files/1001/2001/report.pdf")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=")
                    .contains("X-Amz-Expires=300");
        }
    }

    @Test
    void objectUrlSignerFallsBackToStaticAdapterInNoopModeAndFailsClosedOnMissingCredentials() {
        FileConfiguration config = new FileConfiguration();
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
