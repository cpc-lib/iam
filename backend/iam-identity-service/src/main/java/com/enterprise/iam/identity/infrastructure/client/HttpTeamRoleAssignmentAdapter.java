package com.enterprise.iam.identity.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.identity.application.port.out.TeamRoleAssignmentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * HTTP client adapter invoking {@code iam-organization-service} internal team-role assignment endpoint
 * instead of cross-database SQL writes to {@code iam_team_role} / {@code iam_team_member_role} (DEF-004).
 */
public final class HttpTeamRoleAssignmentAdapter implements TeamRoleAssignmentPort {

    private static final Logger log = LoggerFactory.getLogger(HttpTeamRoleAssignmentAdapter.class);

    private final RestClient restClient;

    public HttpTeamRoleAssignmentAdapter(String organizationBaseUrl) {
        this.restClient = InternalRestClientFactory.create(organizationBaseUrl);
    }

    @Override
    public void assignTeamRole(long tenantId, long userId, long teamRoleId, int durationHours) {
        try {
            restClient.post()
                    .uri("/internal/v1/organizations/team-roles/assign")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "tenantId", tenantId,
                            "userId", userId,
                            "teamRoleId", teamRoleId,
                            "durationHours", durationHours <= 0 ? 168 : durationHours))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to assign team role via iam-organization-service: tenantId={}, userId={}, teamRoleId={}",
                    tenantId, userId, teamRoleId, ex);
            throw new IllegalStateException("IAM_ORGANIZATION_SERVICE_UNAVAILABLE: unable to assign team role", ex);
        }
    }
}
