package cc.ivera.iam.file;

import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.service.CompleteFileUploadUseCase;
import cc.ivera.iam.file.application.service.PurgeReconcileUseCase;
import cc.ivera.iam.file.infrastructure.config.FileAccessConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileCoreConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileLifecycleConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileRepositoryConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileScanConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileStorageConfiguration;
import cc.ivera.iam.file.infrastructure.config.FileUploadConfiguration;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import cc.ivera.iam.file.interfaces.rest.FileReferenceController;
import cc.ivera.iam.file.interfaces.rest.FileUploadController;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production file configuration bean wiring with {@code iam.file.enabled=true} (DEF-013).
 */
class FileBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    FileCoreConfiguration.class,
                    FileRepositoryConfiguration.class,
                    FileUploadConfiguration.class,
                    FileAccessConfiguration.class,
                    FileStorageConfiguration.class,
                    FileScanConfiguration.class,
                    FileLifecycleConfiguration.class,
                    ControllerScanConfiguration.class)
            .withBean(FilePersistenceMapper.class, () -> Mockito.mock(FilePersistenceMapper.class))
            .withPropertyValues(
                    "iam.file.enabled=true",
                    "iam.file.purge.storage=noop");

    @Test
    void wiresAllFileUseCasesStorageAndControllers() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(FileObjectStoragePort.class);
            assertThat(ctx).hasSingleBean(CompleteFileUploadUseCase.class);
            assertThat(ctx).hasSingleBean(PurgeReconcileUseCase.class);
            assertThat(ctx).hasSingleBean(FileUploadController.class);
            assertThat(ctx).hasSingleBean(FileReferenceController.class);
        });
    }

    /** 生产运行由 {@code @SpringBootApplication} 扫描 interfaces 包自动注册 Controller（DEF-028）。 */
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "cc.ivera.iam.file.interfaces.rest")
    static class ControllerScanConfiguration {
    }
}
