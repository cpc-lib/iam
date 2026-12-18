package cc.ivera.iam.authorization.application.port.out;

import java.util.List;

public interface ResourceFieldRepository {

    record ResourceFieldInput(
            String fieldCode,
            String propertyPath,
            String columnName,
            String dataType,
            String sensitiveLevel,
            boolean systemManaged) {
    }

    void replaceFields(long tenantId, long resourceId, List<ResourceFieldInput> fields, long expectedResourceVersion);

    /** Read-only listing of a resource's declared fields (DEF-178). */
    default List<ResourceFieldSummary> listByTenantAndResource(long tenantId, long resourceId) {
        return List.of();
    }

    record ResourceFieldSummary(
            long id,
            long resourceId,
            String fieldCode,
            String propertyPath,
            String columnName,
            String dataType,
            String sensitiveLevel,
            boolean systemManaged,
            String status,
            long version) {
    }
}
