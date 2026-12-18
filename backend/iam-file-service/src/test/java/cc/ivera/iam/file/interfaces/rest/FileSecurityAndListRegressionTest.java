package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.file.application.command.CreateUploadSessionCommand;
import cc.ivera.iam.file.application.command.FileAccessCommand;
import cc.ivera.iam.file.application.exception.FileLockedException;
import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.model.FileReference;
import cc.ivera.iam.file.application.model.UploadSession;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadPartRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.service.AbortFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.AuthorizeFileDownloadUseCase;
import cc.ivera.iam.file.application.service.AuthorizeFilePreviewUseCase;
import cc.ivera.iam.file.application.service.CompleteFileUploadUseCase;
import cc.ivera.iam.file.application.service.CreateFileReferenceUseCase;
import cc.ivera.iam.file.application.service.CreateFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.DeleteLogicalFileUseCase;
import cc.ivera.iam.file.application.service.GetFileUploadSessionUseCase;
import cc.ivera.iam.file.application.service.ListLogicalFilesUseCase;
import cc.ivera.iam.file.application.service.ReportFileUploadPartUseCase;
import cc.ivera.iam.file.application.service.SignPartUploadUseCase;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import cc.ivera.iam.file.domain.model.FileReferenceStatus;
import cc.ivera.iam.file.domain.model.FileReferenceType;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import cc.ivera.iam.file.infrastructure.storage.StaticObjectUrlSignerAdapter;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security & functional regression tests covering DEF-044 (file listing),
 * DEF-048 (filename traversal / MIME block + safe objectKey), and
 * DEF-055 (reference-level download authorization).
 */
class FileSecurityAndListRegressionTest {

    private static final String SHA256 = "a".repeat(64);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void createUploadBlocksTraversalAndHtmlMimeAndUsesServerOwnedObjectKey() {
        FileUploadSessionRepository sessionRepo = Mockito.mock(FileUploadSessionRepository.class);
        FileObjectRepository objectRepo = Mockito.mock(FileObjectRepository.class);
        FileRepository fileRepo = Mockito.mock(FileRepository.class);
        when(sessionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(objectRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(fileRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        AtomicLong seq = new AtomicLong(100L);
        PositiveIdGenerator idGen = seq::incrementAndGet;

        CreateFileUploadSessionUseCase useCase = new CreateFileUploadSessionUseCase(
                sessionRepo, objectRepo, fileRepo, idGen, CLOCK);

        assertThatThrownBy(() -> useCase.execute(new CreateUploadSessionCommand(
                1001L, 2001L, "../evil.pdf", 1024L, SHA256, "application/pdf", 10L, "inst-1", null, "t-1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path traversal");

        assertThatThrownBy(() -> useCase.execute(new CreateUploadSessionCommand(
                1001L, 2001L, "xss.html", 1024L, SHA256, "text/html", 10L, "inst-1", null, "t-2")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blocked");

        useCase.execute(new CreateUploadSessionCommand(
                1001L, 2001L, "Q4 Finance Report (Final).PDF", 1024L, SHA256, "application/pdf", 10L, "inst-1", null, "t-3"));

        ArgumentCaptor<UploadSession> captor = ArgumentCaptor.forClass(UploadSession.class);
        verify(sessionRepo).save(captor.capture());
        assertThat(captor.getValue().objectKey()).matches("^1001/\\d+\\.pdf$");
        assertThat(captor.getValue().objectKey()).doesNotContain("Finance");
    }

    @Test
    void authorizeDownloadEnforcesReferenceResourceBinding() {
        FileRepository fileRepo = Mockito.mock(FileRepository.class);
        FileObjectRepository objectRepo = Mockito.mock(FileObjectRepository.class);
        FileReferenceRepository refRepo = Mockito.mock(FileReferenceRepository.class);
        when(fileRepo.findById(1001L, 5001L)).thenReturn(Optional.of(new FileAggregate(
                5001L, 1001L, 6001L, "doc.pdf", "application/pdf", 1024L, SHA256,
                2001L, FileState.AVAILABLE, FileScanStatus.CLEAN, false, 0L, 1L)));
        when(refRepo.findById(1001L, 7001L)).thenReturn(Optional.of(new FileReference(
                7001L, 1001L, 5001L, 10L, "invoice-A", FileReferenceType.ATTACHMENT,
                0L, 0, FileReferenceStatus.ACTIVE, 1, 0L)));

        AuthorizeFileDownloadUseCase useCase = new AuthorizeFileDownloadUseCase(
                fileRepo, objectRepo, refRepo, () -> 9001L, CLOCK,
                new StaticObjectUrlSignerAdapter("https://storage.local/upload", "https://storage.local/download"));

        // Matching reference passes
        assertThat(useCase.execute(new FileAccessCommand(
                1001L, 5001L, 10L, "invoice-A", 7001L, FileAccessMode.PROXY, false, "t-1")).auditId())
                .isEqualTo(9001L);

        // Mismatched resourceInstanceKey is blocked (DEF-055)
        assertThatThrownBy(() -> useCase.execute(new FileAccessCommand(
                1001L, 5001L, 10L, "invoice-OTHER", 7001L, FileAccessMode.PROXY, false, "t-2")))
                .isInstanceOf(FileLockedException.class);
    }

    @Test
    void listFilesReturnsRealTenantFilesAndRejectsMissingTenant() throws Exception {
        FileRepository fileRepo = Mockito.mock(FileRepository.class);
        when(fileRepo.listByTenant(1001L, 50)).thenReturn(List.of(new FileAggregate(
                5001L, 1001L, 6001L, "doc.pdf", "application/pdf", 2048L, SHA256,
                2001L, FileState.AVAILABLE, FileScanStatus.CLEAN, false, 0L, 1L)));

        FileReferenceController controller = new FileReferenceController(
                Mockito.mock(CreateFileReferenceUseCase.class),
                Mockito.mock(AuthorizeFileDownloadUseCase.class),
                Mockito.mock(AuthorizeFilePreviewUseCase.class),
                Mockito.mock(DeleteLogicalFileUseCase.class),
                new ListLogicalFilesUseCase(fileRepo));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new FileExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/files")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].fileId").value("5001"))
                .andExpect(jsonPath("$.data[0].fileName").value("doc.pdf"));

        mockMvc.perform(get("/api/v1/files")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void uploadSessionEndpointsBlockNonOwnerCallerWith403() throws Exception {
        FileUploadSessionRepository sessionRepo = Mockito.mock(FileUploadSessionRepository.class);
        FileUploadPartRepository partRepo = Mockito.mock(FileUploadPartRepository.class);
        UploadSession ownedBy2001 = new UploadSession(
                8001L, 1001L, 2001L, "secret.pdf", 10_000_000L, SHA256, "application/pdf",
                "upload-remote-1", "iam-files", "1001/8001.pdf", 5_242_880L, 2, 0,
                UploadSessionStatus.UPLOADING, Instant.parse("2026-12-11T00:00:00Z"),
                null, 10_000_000L, 1L, List.of());
        when(sessionRepo.findById(1001L, 8001L)).thenReturn(Optional.of(ownedBy2001));
        when(partRepo.findBySession(1001L, 8001L)).thenReturn(List.of());

        FileUploadController controller = new FileUploadController(
                Mockito.mock(CreateFileUploadSessionUseCase.class),
                Mockito.mock(SignPartUploadUseCase.class),
                Mockito.mock(ReportFileUploadPartUseCase.class),
                Mockito.mock(CompleteFileUploadUseCase.class),
                new GetFileUploadSessionUseCase(sessionRepo, partRepo),
                new AbortFileUploadSessionUseCase(sessionRepo));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new FileExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        TrustedRequestContext owner = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/file-uploads/8001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadId").value("8001"));

        TrustedRequestContext bystander = new TrustedRequestContext(
                1001L, 2999L, 3999L, "tok-2", "req-2", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/file-uploads/8001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, bystander))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_UPLOAD_SESSION_ACCESS_DENIED"));
    }
}
