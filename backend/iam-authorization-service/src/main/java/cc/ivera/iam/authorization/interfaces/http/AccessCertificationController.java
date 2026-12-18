package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.AccessCertificationUseCase;
import cc.ivera.iam.authorization.domain.model.AccessCertificationCampaign;
import cc.ivera.iam.authorization.domain.model.AccessCertificationItem;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * DEF-176 ③: Periodic Access Certification Campaign management endpoints.
 */
@RestController
@RequestMapping("/admin/v1/authorization/certifications")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AccessCertificationController {

    private final AccessCertificationUseCase useCase;

    public AccessCertificationController(AccessCertificationUseCase useCase) {
        this.useCase = Objects.requireNonNull(useCase);
    }

    @GetMapping
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<CampaignDto>>> listCampaigns(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        List<CampaignDto> list = useCase.listCampaigns(tenantId).stream()
                .map(CampaignDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(list, UUID.randomUUID().toString()));
    }

    @PostMapping
    @RequirePermission(resource = "role-permission", operation = "replace")
    public ResponseEntity<ApiResponse<CreateCampaignResponse>> createCampaign(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody CreateCampaignRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var result = useCase.createCampaign(tenantId, actorId, body.campaignName(), body.description(), body.dueAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                new CreateCampaignResponse(CampaignDto.from(result.campaign()), result.itemCount()),
                UUID.randomUUID().toString()));
    }

    @GetMapping("/{campaignId}/items")
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<ItemDto>>> listItems(
            @PathVariable long campaignId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        List<ItemDto> items = useCase.listItems(tenantId, campaignId).stream()
                .map(ItemDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, UUID.randomUUID().toString()));
    }

    @PostMapping("/{campaignId}/items/{itemId}/decide")
    @RequirePermission(resource = "role-permission", operation = "replace")
    public ResponseEntity<ApiResponse<ItemDto>> decideItem(
            @PathVariable long campaignId,
            @PathVariable long itemId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody DecideItemRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long reviewerId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var updated = useCase.decideItem(
                tenantId, campaignId, itemId, reviewerId, body.decision(), body.comment());
        return ResponseEntity.ok(ApiResponse.ok(ItemDto.from(updated), UUID.randomUUID().toString()));
    }

    @PostMapping("/{campaignId}/close")
    @RequirePermission(resource = "role-permission", operation = "replace")
    public ResponseEntity<ApiResponse<CampaignDto>> closeCampaign(
            @PathVariable long campaignId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var closed = useCase.closeCampaign(tenantId, campaignId, actorId);
        return ResponseEntity.ok(ApiResponse.ok(CampaignDto.from(closed), UUID.randomUUID().toString()));
    }

    public record CreateCampaignRequest(
            @NotBlank @Size(max = 128) String campaignName,
            @Size(max = 500) String description,
            Instant dueAt) {
    }

    public record DecideItemRequest(
            @NotBlank String decision,
            @Size(max = 500) String comment) {
    }

    public record CampaignDto(
            String id,
            String tenantId,
            String campaignName,
            String description,
            String status,
            Instant dueAt,
            String createdBy,
            String closedBy,
            Instant closedAt,
            @NumericLong long version,
            Instant createdAt) {
        static CampaignDto from(AccessCertificationCampaign c) {
            return new CampaignDto(
                    String.valueOf(c.id()),
                    String.valueOf(c.tenantId()),
                    c.campaignName(),
                    c.description(),
                    c.status(),
                    c.dueAt(),
                    String.valueOf(c.createdBy()),
                    c.closedBy() == null ? null : String.valueOf(c.closedBy()),
                    c.closedAt(),
                    c.version(),
                    c.createdAt());
        }
    }

    public record CreateCampaignResponse(CampaignDto campaign, int itemCount) {
    }

    public record ItemDto(
            String id,
            String campaignId,
            String roleId,
            String permissionId,
            String resourceCode,
            String operationCode,
            String decision,
            String reviewerId,
            String reviewComment,
            Instant reviewedAt,
            @NumericLong long version) {
        static ItemDto from(AccessCertificationItem i) {
            return new ItemDto(
                    String.valueOf(i.id()),
                    String.valueOf(i.campaignId()),
                    String.valueOf(i.roleId()),
                    String.valueOf(i.permissionId()),
                    i.resourceCode(),
                    i.operationCode(),
                    i.decision(),
                    i.reviewerId() == null ? null : String.valueOf(i.reviewerId()),
                    i.reviewComment(),
                    i.reviewedAt(),
                    i.version());
        }
    }
}
