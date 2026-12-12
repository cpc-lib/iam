package cc.ivera.iam.common.web;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Unified HTTP response envelope shared by all IAM services (SPEC §1.6).
 *
 * <p>{@code success}/{@code code} identify the outcome, {@code message} carries an optional human readable
 * explanation, {@code data} the payload and {@code traceId} the request correlation id. Null members are
 * omitted from the JSON payload so error responses stay minimal.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        String code,
        String message,
        T data,
        String traceId) {

    public ApiResponse(boolean success, String code, T data, String traceId) {
        this(success, code, null, data, traceId);
    }

    public static <T> ApiResponse<T> ok(T data, String traceId) {
        return new ApiResponse<>(true, "OK", null, data, traceId);
    }

    public static <T> ApiResponse<T> created(T data, String traceId) {
        return new ApiResponse<>(true, "CREATED", null, data, traceId);
    }

    public static <T> ApiResponse<T> accepted(T data, String traceId) {
        return new ApiResponse<>(true, "ACCEPTED", null, data, traceId);
    }

    public static <T> ApiResponse<T> error(String code, String traceId) {
        return new ApiResponse<>(false, code, null, null, traceId);
    }

    public static <T> ApiResponse<T> error(String code, String message, String traceId) {
        return new ApiResponse<>(false, code, message, null, traceId);
    }
}
