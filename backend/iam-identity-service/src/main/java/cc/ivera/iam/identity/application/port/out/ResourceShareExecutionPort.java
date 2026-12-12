package cc.ivera.iam.identity.application.port.out;

public interface ResourceShareExecutionPort {

    void grantResourceShare(long tenantId, long userId, long resourceId, int durationHours);
}
