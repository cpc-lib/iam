package cc.ivera.iam.job.application.service;

import cc.ivera.iam.job.application.port.out.JobDefinitionRepository;
import cc.ivera.iam.job.domain.model.JobDefinition;

import java.util.List;

public class ListJobsUseCase {

    private final JobDefinitionRepository jobDefinitionRepository;

    public ListJobsUseCase(JobDefinitionRepository jobDefinitionRepository) {
        this.jobDefinitionRepository = jobDefinitionRepository;
    }

    public List<JobDefinition> listJobs() {
        return jobDefinitionRepository.findAll();
    }
}
