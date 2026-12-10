package com.enterprise.iam.file;

import com.enterprise.iam.file.application.port.out.FileObjectStoragePort;
import com.enterprise.iam.file.application.service.CompleteFileUploadUseCase;
import com.enterprise.iam.file.application.service.PurgeReconcileUseCase;
import com.enterprise.iam.file.infrastructure.config.FileConfiguration;
import com.enterprise.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import com.enterprise.iam.file.interfaces.rest.FileReferenceController;
import com.enterprise.iam.file.interfaces.rest.FileUploadController;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full production {@link FileConfiguration} bean wiring with {@code iam.file.enabled=true} (DEF-013).
 */
class FileBeanAssemblyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(FileConfiguration.class)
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
}
