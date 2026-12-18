package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.domain.service.EntitlementDiffCalculator;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Manages standard tenant menu subscription packages (SPEC 48 §16.4.3).
 */
public class ManageTenantPackageUseCase {

    private final TenantPackageRepository packageRepository;
    private final PlatformMenuRepository platformMenuRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public ManageTenantPackageUseCase(
            TenantPackageRepository packageRepository,
            PlatformMenuRepository platformMenuRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.packageRepository = Objects.requireNonNull(packageRepository);
        this.platformMenuRepository = Objects.requireNonNull(platformMenuRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public List<PackageSummary> listPackages() {
        return packageRepository.findAll().stream()
                .map(pkg -> new PackageSummary(
                        pkg,
                        packageRepository.findMenuIdsByPackageId(pkg.id()),
                        packageRepository.countBoundActiveTenants(pkg.id())))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public PackageSummary createPackage(CreatePackageCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String code = requireCode(command.packageCode());
        String name = requireName(command.packageName());
        if (packageRepository.findByCode(code).isPresent()) {
            throw new IllegalStateException("tenant package code already exists: " + code);
        }

        List<PlatformMenu> catalog = platformMenuRepository.findAll(null, null);
        var diff = EntitlementDiffCalculator.compute(catalog, command.platformMenuIds(), List.of());

        Instant now = clock.instant();
        TenantPackage pkg = new TenantPackage(
                idGenerator.nextId(),
                code,
                name,
                trimToNull(command.description()),
                command.defaultMaxUsers() > 0 ? command.defaultMaxUsers() : 50,
                command.defaultMaxStorageBytes() > 0 ? command.defaultMaxStorageBytes() : 10_737_418_240L,
                "ACTIVE",
                0L,
                now,
                now);
        packageRepository.save(pkg);
        packageRepository.replacePackageMenus(pkg.id(), diff.effectiveMenuIds());
        return new PackageSummary(pkg, diff.effectiveMenuIds(), 0L);
    }

    @Transactional(rollbackFor = Exception.class)
    public PackageSummary updatePackage(UpdatePackageCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        TenantPackage existing = packageRepository.findById(command.packageId())
                .orElseThrow(() -> PlatformGovernanceException.packageNotFound(command.packageId()));

        String nextStatus = command.status() == null || command.status().isBlank()
                ? existing.status()
                : command.status().trim().toUpperCase();
        if (!"ACTIVE".equals(nextStatus) && !"DISABLED".equals(nextStatus)) {
            throw new IllegalArgumentException("status must be ACTIVE or DISABLED");
        }
        long boundTenants = packageRepository.countBoundActiveTenants(existing.id());
        if ("DISABLED".equals(nextStatus) && boundTenants > 0) {
            throw PlatformGovernanceException.packageInUse(existing.id(), boundTenants);
        }

        List<PlatformMenu> catalog = platformMenuRepository.findAll(null, null);
        var diff = EntitlementDiffCalculator.compute(catalog, command.platformMenuIds(), List.of());

        TenantPackage updated = new TenantPackage(
                existing.id(),
                existing.packageCode(),
                requireName(command.packageName()),
                trimToNull(command.description()),
                command.defaultMaxUsers() > 0 ? command.defaultMaxUsers() : existing.defaultMaxUsers(),
                command.defaultMaxStorageBytes() > 0 ? command.defaultMaxStorageBytes() : existing.defaultMaxStorageBytes(),
                nextStatus,
                existing.version() + 1,
                existing.createdAt(),
                clock.instant());
        packageRepository.update(updated, command.version());
        packageRepository.replacePackageMenus(existing.id(), diff.effectiveMenuIds());
        return new PackageSummary(updated, diff.effectiveMenuIds(), boundTenants);
    }

    private static String requireCode(String raw) {
        if (raw == null || !raw.trim().matches("^[A-Z][A-Z0-9_]{1,63}$")) {
            throw new IllegalArgumentException("packageCode must match ^[A-Z][A-Z0-9_]{1,63}$");
        }
        return raw.trim();
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank() || raw.trim().length() > 128) {
            throw new IllegalArgumentException("packageName must be 1..128 characters");
        }
        return raw.trim();
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record CreatePackageCommand(
            String packageCode,
            String packageName,
            String description,
            int defaultMaxUsers,
            long defaultMaxStorageBytes,
            List<Long> platformMenuIds) {
    }

    public record UpdatePackageCommand(
            long packageId,
            long version,
            String packageName,
            String description,
            int defaultMaxUsers,
            long defaultMaxStorageBytes,
            String status,
            List<Long> platformMenuIds) {
    }

    public record PackageSummary(
            TenantPackage tenantPackage,
            List<Long> platformMenuIds,
            long boundTenantCount) {
    }
}
