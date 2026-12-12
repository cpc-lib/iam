package cc.ivera.iam.file.application.port.out;

/**
 * Atomic tenant storage quota enforcement across upload init, complete, abort, and delete (DEF-119).
 */
public interface TenantQuotaEnforcementPort {

    void reserveForUpload(long tenantId, long bytes);

    void commitReserved(long tenantId, long bytes);

    void commitInstant(long tenantId, long bytes);

    void releaseReservation(long tenantId, long bytes);

    void releaseUsed(long tenantId, long bytes);
}
