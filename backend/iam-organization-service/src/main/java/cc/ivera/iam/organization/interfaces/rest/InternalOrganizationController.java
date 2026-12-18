package cc.ivera.iam.organization.interfaces.rest;

import cc.ivera.iam.organization.application.service.AssignTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationLeaderChainUseCase;
import cc.ivera.iam.organization.application.service.ValidateAssignmentTargetsUseCase;
import cc.ivera.iam.organization.domain.model.OrganizationLeaderChainItem;
import cc.ivera.iam.common.web.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/organizations")
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class InternalOrganizationController {

    private final GetOrganizationLeaderChainUseCase getOrganizationLeaderChainUseCase;
    private final AssignTeamRoleUseCase assignTeamRoleUseCase;
    private final ValidateAssignmentTargetsUseCase validateAssignmentTargetsUseCase;

    public InternalOrganizationController(
            GetOrganizationLeaderChainUseCase getOrganizationLeaderChainUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase) {
        this(getOrganizationLeaderChainUseCase, assignTeamRoleUseCase, null);
    }

    public InternalOrganizationController(
            GetOrganizationLeaderChainUseCase getOrganizationLeaderChainUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase,
            ValidateAssignmentTargetsUseCase validateAssignmentTargetsUseCase) {
        this.getOrganizationLeaderChainUseCase = Objects.requireNonNull(getOrganizationLeaderChainUseCase);
        this.assignTeamRoleUseCase = assignTeamRoleUseCase;
        this.validateAssignmentTargetsUseCase = validateAssignmentTargetsUseCase;
    }

    @GetMapping("/leader-chain")
    public ResponseEntity<ApiResponse<List<LeaderChainItemDto>>> getLeaderChain(
            @RequestParam long tenantId,
            @RequestParam long departmentId,
            @RequestParam(defaultValue = "10") int maxLevel) {
        String traceId = UUID.randomUUID().toString();
        List<LeaderChainItemDto> dtos = getOrganizationLeaderChainUseCase
                .getLeaderChain(tenantId, departmentId, maxLevel)
                .stream()
                .map(LeaderChainItemDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/teams/{teamId}/members")
    public ResponseEntity<ApiResponse<List<String>>> getActiveTeamMembers(
            @RequestParam long tenantId,
            @PathVariable long teamId) {
        String traceId = UUID.randomUUID().toString();
        List<String> userIds = getOrganizationLeaderChainUseCase
                .getActiveTeamMemberUserIds(tenantId, teamId)
                .stream()
                .map(Long::toUnsignedString)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(userIds, traceId));
    }

    @PostMapping("/team-roles/assign")
    public ResponseEntity<ApiResponse<Map<String, Object>>> assignTeamRoleByApproval(
            @Valid @RequestBody AssignTeamRoleApprovalRequest request) {
        String traceId = UUID.randomUUID().toString();
        if (assignTeamRoleUseCase == null) {
            throw new IllegalStateException("assignTeamRoleUseCase is not configured");
        }
        int hours = (request.durationHours() == null || request.durationHours() <= 0) ? 168 : request.durationHours();
        var result = assignTeamRoleUseCase.assignByApproval(
                request.tenantId(), request.userId(), request.teamRoleId(), hours);
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "teamMemberRoleId", Long.toUnsignedString(result.teamMemberRoleId()),
                        "status", result.status().name()),
                traceId));
    }

    @PostMapping("/assignments/validate-targets")
    public ResponseEntity<ApiResponse<TargetValidationResponse>> validateAssignmentTargets(
            @Valid @RequestBody ValidateTargetsRequest request) {
        String traceId = UUID.randomUUID().toString();
        if (validateAssignmentTargetsUseCase == null) {
            return ResponseEntity.ok(ApiResponse.ok(new TargetValidationResponse(true, null), traceId));
        }
        var result = validateAssignmentTargetsUseCase.validate(
                request.tenantId(), request.departmentIds(), request.positionIds());
        return ResponseEntity.ok(ApiResponse.ok(
                new TargetValidationResponse(result.valid(), result.reason()), traceId));
    }

    public record ValidateTargetsRequest(
            @NotNull Long tenantId,
            List<Long> departmentIds,
            List<Long> positionIds) {
    }

    public record TargetValidationResponse(boolean valid, String reason) {
    }

    public record AssignTeamRoleApprovalRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotNull Long teamRoleId,
            Integer durationHours) {
    }

    public record LeaderChainItemDto(
            int level,
            String departmentId,
            String orgCode,
            String orgName,
            String leaderUserId) {

        public static LeaderChainItemDto from(OrganizationLeaderChainItem item) {
            return new LeaderChainItemDto(
                    item.level(),
                    Long.toUnsignedString(item.departmentId()),
                    item.orgCode(),
                    item.orgName(),
                    item.leaderUserId() == null ? null : Long.toUnsignedString(item.leaderUserId()));
        }
    }
}
