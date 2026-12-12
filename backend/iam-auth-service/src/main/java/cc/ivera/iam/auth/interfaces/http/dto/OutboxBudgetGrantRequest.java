package cc.ivera.iam.auth.interfaces.http.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 追加人工重投额度的请求。{@code reason} 必填，用于在服务日志中留下"为什么追加"的审计线索。
 *
 * @param grantedReplays 本次追加的重投次数（缺省 0 无法通过 {@link Positive} 校验），
 *                       实际上限由服务端 {@code max-grant-per-request} 再校验
 * @param reason         追加原因，必填，最长 200 字符
 */
public record OutboxBudgetGrantRequest(
        @Positive int grantedReplays,
        @NotBlank @Size(max = 200) String reason) {
}
