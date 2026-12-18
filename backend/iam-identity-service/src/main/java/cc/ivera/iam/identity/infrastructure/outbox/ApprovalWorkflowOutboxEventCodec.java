package cc.ivera.iam.identity.infrastructure.outbox;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Objects;

/**
 * 审批命令事件的严格、带版本 JSON 编解码器（SPEC §5.4）。
 *
 * <p>严格性要求：拒绝未知字段、拒绝标量强制转换、拒绝重复键与尾随内容；
 * 64 位 ID 一律以十进制字符串传输，解析失败即视为格式非法（不可重试）。</p>
 */
public final class ApprovalWorkflowOutboxEventCodec {

    public static final int SCHEMA_VERSION = 1;

    private static final int MAX_TARGET_NAME_LENGTH = 128;
    private static final int MAX_JUSTIFICATION_LENGTH = 1000;
    private static final int MAX_REASON_LENGTH = 512;

    private final ObjectMapper mapper;

    public ApprovalWorkflowOutboxEventCodec(ObjectMapper applicationMapper) {
        Objects.requireNonNull(applicationMapper, "applicationMapper must not be null");
        JsonFactory strictFactory = (JsonFactory) applicationMapper.getFactory()
                .rebuild()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .build();
        ObjectMapper strictMapper = applicationMapper.copyWith(strictFactory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        strictMapper.setConfig(strictMapper.getDeserializationConfig()
                .without(MapperFeature.ALLOW_COERCION_OF_SCALARS));
        strictMapper.setConfig(strictMapper.getSerializationConfig()
                .without(MapperFeature.ALLOW_COERCION_OF_SCALARS));
        this.mapper = strictMapper;
    }

    public String encodeSubmit(ApprovalWorkflowOutboxPort.SubmitCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return encode(SubmitPayload.from(command));
    }

    public String encodeCancel(ApprovalWorkflowOutboxPort.CancelCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return encode(CancelPayload.from(command));
    }

    public String encodeResubmit(ApprovalWorkflowOutboxPort.ResubmitCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        return encode(ResubmitPayload.from(command));
    }

    public ApprovalWorkflowOutboxPort.SubmitCommand decodeSubmit(String payload) {
        return decode(payload, SubmitPayload.class).toCommand();
    }

    public ApprovalWorkflowOutboxPort.CancelCommand decodeCancel(String payload) {
        return decode(payload, CancelPayload.class).toCommand();
    }

    public ApprovalWorkflowOutboxPort.ResubmitCommand decodeResubmit(String payload) {
        return decode(payload, ResubmitPayload.class).toCommand();
    }

    private String encode(Object payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new EventFormatException("approval workflow event could not be encoded", exception);
        }
    }

    private <T> T decode(String payload, Class<T> type) {
        try {
            return mapper.readValue(payload, type);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new EventFormatException("approval workflow event payload is invalid", exception);
        }
    }

    static long parsePositiveId(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        long parsed = Long.parseUnsignedLong(value.trim());
        if (parsed <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return parsed;
    }

    static String requireText(String value, String name, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds " + maxLength + " characters");
        }
        return trimmed;
    }

    private static Long parseNullableId(String value, String name) {
        return value == null || value.isBlank() ? null : parsePositiveId(value, name);
    }

    private static void requireSchemaVersion(int schemaVersion) {
        if (schemaVersion != SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported approval workflow schemaVersion");
        }
    }

    /** 事件载荷格式非法：relay 侧应转为不可重试失败，直接进死信。 */
    public static final class EventFormatException extends RuntimeException {

        public EventFormatException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private record SubmitPayload(
            int schemaVersion,
            String tenantId,
            String requestId,
            String applicantUserId,
            String applicantDepartmentId,
            String applicantPositionId,
            String requestType,
            String targetId,
            String targetName,
            String justification,
            int durationHours,
            String aggregateVersion) {

        static SubmitPayload from(ApprovalWorkflowOutboxPort.SubmitCommand command) {
            return new SubmitPayload(
                    SCHEMA_VERSION,
                    Long.toUnsignedString(command.tenantId()),
                    Long.toUnsignedString(command.requestId()),
                    Long.toUnsignedString(command.applicantUserId()),
                    command.applicantDepartmentId() == null
                            ? null : Long.toUnsignedString(command.applicantDepartmentId()),
                    command.applicantPositionId() == null
                            ? null : Long.toUnsignedString(command.applicantPositionId()),
                    command.requestType() == null ? null : command.requestType().name(),
                    Long.toUnsignedString(command.targetId()),
                    command.targetName(),
                    command.justification(),
                    command.durationHours(),
                    Long.toUnsignedString(command.aggregateVersion()));
        }

        ApprovalWorkflowOutboxPort.SubmitCommand toCommand() {
            requireSchemaVersion(schemaVersion);
            if (requestType == null) {
                throw new IllegalArgumentException("requestType must not be null");
            }
            if (durationHours <= 0) {
                throw new IllegalArgumentException("durationHours must be positive");
            }
            return new ApprovalWorkflowOutboxPort.SubmitCommand(
                    parsePositiveId(tenantId, "tenantId"),
                    parsePositiveId(requestId, "requestId"),
                    parsePositiveId(applicantUserId, "applicantUserId"),
                    parseNullableId(applicantDepartmentId, "applicantDepartmentId"),
                    parseNullableId(applicantPositionId, "applicantPositionId"),
                    ApprovalRequestType.valueOf(requestType),
                    parsePositiveId(targetId, "targetId"),
                    requireText(targetName, "targetName", MAX_TARGET_NAME_LENGTH),
                    requireText(justification, "justification", MAX_JUSTIFICATION_LENGTH),
                    durationHours,
                    parsePositiveId(aggregateVersion, "aggregateVersion"));
        }
    }

    private record CancelPayload(
            int schemaVersion,
            String tenantId,
            String requestId,
            String applicantUserId,
            String reason,
            String aggregateVersion) {

        static CancelPayload from(ApprovalWorkflowOutboxPort.CancelCommand command) {
            return new CancelPayload(
                    SCHEMA_VERSION,
                    Long.toUnsignedString(command.tenantId()),
                    Long.toUnsignedString(command.requestId()),
                    Long.toUnsignedString(command.applicantUserId()),
                    command.reason(),
                    Long.toUnsignedString(command.aggregateVersion()));
        }

        ApprovalWorkflowOutboxPort.CancelCommand toCommand() {
            requireSchemaVersion(schemaVersion);
            return new ApprovalWorkflowOutboxPort.CancelCommand(
                    parsePositiveId(tenantId, "tenantId"),
                    parsePositiveId(requestId, "requestId"),
                    parsePositiveId(applicantUserId, "applicantUserId"),
                    reason == null || reason.isBlank()
                            ? "Cancelled by applicant"
                            : requireText(reason, "reason", MAX_REASON_LENGTH),
                    parsePositiveId(aggregateVersion, "aggregateVersion"));
        }
    }

    private record ResubmitPayload(
            int schemaVersion,
            String tenantId,
            String requestId,
            String applicantUserId,
            String justification,
            int durationHours,
            String aggregateVersion) {

        static ResubmitPayload from(ApprovalWorkflowOutboxPort.ResubmitCommand command) {
            return new ResubmitPayload(
                    SCHEMA_VERSION,
                    Long.toUnsignedString(command.tenantId()),
                    Long.toUnsignedString(command.requestId()),
                    Long.toUnsignedString(command.applicantUserId()),
                    command.justification(),
                    command.durationHours(),
                    Long.toUnsignedString(command.aggregateVersion()));
        }

        ApprovalWorkflowOutboxPort.ResubmitCommand toCommand() {
            requireSchemaVersion(schemaVersion);
            if (durationHours <= 0) {
                throw new IllegalArgumentException("durationHours must be positive");
            }
            return new ApprovalWorkflowOutboxPort.ResubmitCommand(
                    parsePositiveId(tenantId, "tenantId"),
                    parsePositiveId(requestId, "requestId"),
                    parsePositiveId(applicantUserId, "applicantUserId"),
                    requireText(justification, "justification", MAX_JUSTIFICATION_LENGTH),
                    durationHours,
                    parsePositiveId(aggregateVersion, "aggregateVersion"));
        }
    }
}
