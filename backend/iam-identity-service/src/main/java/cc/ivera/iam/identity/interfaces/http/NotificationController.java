package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.core.pagination.CursorPageResult;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.application.service.ManageNotificationCenterUseCase;
import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Unified notification center endpoints (DEF-177 ①):
 * - /api/v1/notifications/** : authenticated user's own inbox
 * - /admin/v1/notifications/** : tenant notification channel config & admin dispatch
 */
@RestController
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class NotificationController {

    private final ManageNotificationCenterUseCase useCase;

    public NotificationController(ManageNotificationCenterUseCase useCase) {
        this.useCase = Objects.requireNonNull(useCase);
    }

    @GetMapping("/api/v1/notifications")
    public ResponseEntity<ApiResponse<CursorPageResult<NotificationItemResponse>>> listMyNotifications(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @RequestParam(value = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false, defaultValue = "20") Integer limit,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        CursorPageResult<NotificationMessage> page =
                useCase.listUserInbox(tenantId, userId, unreadOnly, cursor, limit);
        List<NotificationItemResponse> items = page.items().stream()
                .map(NotificationItemResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(
                new CursorPageResult<>(items, page.nextCursor(), page.hasMore(), page.limit()),
                UUID.randomUUID().toString()));
    }

    @GetMapping("/api/v1/notifications/unread-count")
    public ResponseEntity<ApiResponse<UnreadCountResponse>> unreadCount(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        long count = useCase.countUnread(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok(new UnreadCountResponse(count), UUID.randomUUID().toString()));
    }

    @PostMapping("/api/v1/notifications/{notificationId}/read")
    public ResponseEntity<ApiResponse<MarkReadResponse>> markRead(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long notificationId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        boolean updated = useCase.markRead(tenantId, userId, notificationId);
        return ResponseEntity.ok(ApiResponse.ok(new MarkReadResponse(updated ? 1 : 0), UUID.randomUUID().toString()));
    }

    @PostMapping("/api/v1/notifications/read-all")
    public ResponseEntity<ApiResponse<MarkReadResponse>> markAllRead(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        int updated = useCase.markAllRead(tenantId, userId);
        return ResponseEntity.ok(ApiResponse.ok(new MarkReadResponse(updated), UUID.randomUUID().toString()));
    }

    @PostMapping("/admin/v1/notifications/send")
    @RequirePermission(resource = "user", operation = "update")
    public ResponseEntity<ApiResponse<NotificationItemResponse>> send(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody SendNotificationRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        NotificationMessage sent = useCase.sendNotification(
                tenantId,
                request.recipientUserId(),
                request.category(),
                request.severity(),
                request.title(),
                request.content(),
                request.actionUrl(),
                request.channelType(),
                actorId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(NotificationItemResponse.from(sent), UUID.randomUUID().toString()));
    }

    @GetMapping("/admin/v1/notifications/channels")
    @RequirePermission(resource = "tenant", operation = "read")
    public ResponseEntity<ApiResponse<List<NotificationChannelResponse>>> listChannels(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<NotificationChannelResponse> items = useCase.listChannels(tenantId).stream()
                .map(NotificationChannelResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, UUID.randomUUID().toString()));
    }

    @PutMapping("/admin/v1/notifications/channels/{channelType}")
    @RequirePermission(resource = "user", operation = "update")
    public ResponseEntity<ApiResponse<NotificationChannelResponse>> upsertChannel(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable String channelType,
            @Valid @RequestBody UpsertNotificationChannelRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        NotificationChannelConfig saved = useCase.upsertChannel(
                tenantId,
                channelType,
                request.channelName(),
                request.endpointUrl(),
                request.enabled(),
                request.quietHoursStart(),
                request.quietHoursEnd(),
                actorId);
        return ResponseEntity.ok(ApiResponse.ok(NotificationChannelResponse.from(saved), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", ex.getMessage(), UUID.randomUUID().toString()));
    }

    public record SendNotificationRequest(
            @Positive long recipientUserId,
            String category,
            String severity,
            @NotBlank String title,
            @NotBlank String content,
            String actionUrl,
            String channelType) {
    }

    public record UpsertNotificationChannelRequest(
            @NotBlank String channelName,
            String endpointUrl,
            boolean enabled,
            String quietHoursStart,
            String quietHoursEnd) {
    }

    public record UnreadCountResponse(long unreadCount) {
    }

    public record MarkReadResponse(int updatedCount) {
    }

    public record NotificationItemResponse(
            String id,
            String tenantId,
            String recipientUserId,
            String category,
            String severity,
            String title,
            String content,
            String actionUrl,
            String channelType,
            String deliveryStatus,
            boolean read,
            Instant readAt,
            Instant createdAt) {

        static NotificationItemResponse from(NotificationMessage m) {
            return new NotificationItemResponse(
                    String.valueOf(m.id()),
                    String.valueOf(m.tenantId()),
                    String.valueOf(m.recipientUserId()),
                    m.category(),
                    m.severity(),
                    m.title(),
                    m.content(),
                    m.actionUrl(),
                    m.channelType(),
                    m.deliveryStatus(),
                    m.isRead(),
                    m.readAt(),
                    m.createdAt());
        }
    }

    public record NotificationChannelResponse(
            String id,
            String tenantId,
            String channelType,
            String channelName,
            String endpointUrl,
            boolean enabled,
            String quietHoursStart,
            String quietHoursEnd,
            Instant updatedAt) {

        static NotificationChannelResponse from(NotificationChannelConfig c) {
            return new NotificationChannelResponse(
                    String.valueOf(c.id()),
                    String.valueOf(c.tenantId()),
                    c.channelType(),
                    c.channelName(),
                    c.endpointUrl(),
                    c.enabled(),
                    c.quietHoursStart(),
                    c.quietHoursEnd(),
                    c.updatedAt());
        }
    }
}
