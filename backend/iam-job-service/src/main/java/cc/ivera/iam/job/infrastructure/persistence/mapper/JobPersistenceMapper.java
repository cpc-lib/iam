package cc.ivera.iam.job.infrastructure.persistence.mapper;

import cc.ivera.iam.job.infrastructure.persistence.row.JobDefinitionRow;
import cc.ivera.iam.job.infrastructure.persistence.row.JobExecutionLogRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface JobPersistenceMapper {

    List<JobDefinitionRow> findAllDefinitions();

    JobDefinitionRow findDefinitionByCode(@Param("jobCode") String jobCode);

    int insertDefinition(JobDefinitionRow row);

    int updateDefinition(JobDefinitionRow row);

    int insertExecutionLog(JobExecutionLogRow row);

    int updateExecutionLog(JobExecutionLogRow row);

    List<JobExecutionLogRow> findExecutionLogsByCode(@Param("jobCode") String jobCode, @Param("limit") int limit);

    JobExecutionLogRow findExecutionLogById(@Param("id") long id);

    int deleteExecutionLogsBefore(@Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
