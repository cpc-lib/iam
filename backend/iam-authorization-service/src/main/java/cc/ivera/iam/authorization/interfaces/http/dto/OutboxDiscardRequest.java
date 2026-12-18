package cc.ivera.iam.authorization.interfaces.http.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 放弃死信事件的请求（DEF-171：authorization Outbox 治理）。{@code reason} 必填，
 * 用于在服务日志中留下"为什么放弃"的审计线索。
 *
 * @param reason 放弃原因（必须说明已完成的业务侧补偿方式），必填，最长 200 字符
 */
public record OutboxDiscardRequest(
        @NotBlank @Size(max = 200) String reason) {
}
