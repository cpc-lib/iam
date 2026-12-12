package cc.ivera.iam.organization.infrastructure.config;

import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.organization.application.port.out.TeamMemberRepository;
import cc.ivera.iam.organization.application.port.out.TeamMemberRoleRepository;
import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.application.port.out.TeamRoleRepository;
import cc.ivera.iam.organization.infrastructure.client.HttpIdentityDepartmentMemberAdapter;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcOrganizationRepository;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcPositionRepository;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcTeamMemberRepository;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcTeamMemberRoleRepository;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcTeamRepository;
import cc.ivera.iam.organization.infrastructure.persistence.JdbcTeamRoleRepository;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 组织服务出站仓储与 HTTP 目录客户端装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationRepositoryConfiguration {

    @Bean
    public DepartmentMemberDirectoryPort departmentMemberDirectoryPort(
            @Value("${iam.identity.base-url:http://localhost:8082}") String identityBaseUrl,
            ObjectMapper objectMapper,
            PositionRepository positionRepository) {
        return new HttpIdentityDepartmentMemberAdapter(identityBaseUrl, objectMapper, positionRepository);
    }

    @Bean
    public OrganizationRepository organizationRepository(
            OrganizationPersistenceMapper mapper,
            DepartmentMemberDirectoryPort departmentMemberDirectoryPort) {
        return new JdbcOrganizationRepository(mapper, departmentMemberDirectoryPort);
    }

    @Bean
    public PositionRepository positionRepository(OrganizationPersistenceMapper mapper) {
        return new JdbcPositionRepository(mapper);
    }

    @Bean
    public TeamRepository teamRepository(OrganizationPersistenceMapper mapper) {
        return new JdbcTeamRepository(mapper);
    }

    @Bean
    public TeamMemberRepository teamMemberRepository(OrganizationPersistenceMapper mapper) {
        return new JdbcTeamMemberRepository(mapper);
    }

    @Bean
    public TeamRoleRepository teamRoleRepository(OrganizationPersistenceMapper mapper) {
        return new JdbcTeamRoleRepository(mapper);
    }

    @Bean
    public TeamMemberRoleRepository teamMemberRoleRepository(OrganizationPersistenceMapper mapper) {
        return new JdbcTeamMemberRoleRepository(mapper);
    }
}
