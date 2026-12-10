package com.enterprise.iam.file.application.service;

import com.enterprise.iam.file.application.model.FileAggregate;
import com.enterprise.iam.file.application.port.out.FileRepository;

import java.util.List;
import java.util.Objects;

/**
 * Lists non-deleted logical files belonging to a tenant with a bounded page cap (DEF-044).
 */
public final class ListLogicalFilesUseCase {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final FileRepository fileRepository;

    public ListLogicalFilesUseCase(FileRepository fileRepository) {
        this.fileRepository = Objects.requireNonNull(fileRepository);
    }

    public List<FileAggregate> list(long tenantId, int limit) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        int safeLimit = limit > 0 ? Math.min(limit, MAX_LIMIT) : DEFAULT_LIMIT;
        return fileRepository.listByTenant(tenantId, safeLimit);
    }
}
