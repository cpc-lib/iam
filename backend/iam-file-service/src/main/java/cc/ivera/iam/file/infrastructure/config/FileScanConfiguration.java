package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.port.out.FileScanPort;
import cc.ivera.iam.file.application.port.out.FileScanRepository;
import cc.ivera.iam.file.application.service.FileScanningUseCase;
import cc.ivera.iam.file.application.service.ScanRetryPolicy;
import cc.ivera.iam.file.domain.model.ScanPolicy;
import cc.ivera.iam.file.infrastructure.scan.FileScanAdapters;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 文件病毒扫描策略与扫描用例装配（SPEC 35）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileScanConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public FileScanPort fileScanPort(FileWorkerProperties properties) {
        FileWorkerProperties.Scan scan = properties.getScan();
        // Fails bean startup with IllegalStateException when noop is selected while
        // scan-required=true (SPEC 35 §10).
        return FileScanAdapters.create(
                scan.getAdapter(), scan.isScanRequired(), scan.getBlockedExtensions());
    }

    @Bean
    public ScanPolicy scanPolicy(FileWorkerProperties properties) {
        return new ScanPolicy(
                properties.getScan().isScanRequired(),
                true,
                properties.getScan().getMaxAttempts());
    }

    @Bean
    public ScanRetryPolicy scanRetryPolicy(FileWorkerProperties properties) {
        FileWorkerProperties.Scan scan = properties.getScan();
        return new ScanRetryPolicy(scan.getBackoffBase(), scan.getBackoffCap());
    }

    @Bean
    public FileScanningUseCase fileScanningUseCase(
            FileScanRepository fileScanRepository,
            FileScanPort fileScanPort,
            ScanPolicy scanPolicy,
            ScanRetryPolicy scanRetryPolicy,
            FileWorkerProperties properties,
            Clock fileClock) {
        return new FileScanningUseCase(
                fileScanRepository,
                fileScanPort,
                scanPolicy,
                scanRetryPolicy,
                properties.getScan().getAdapter(),
                fileClock);
    }
}
