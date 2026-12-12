package cc.ivera.iam.auth.interfaces.http.dto;

public record RevokeSessionRequest(
        String reason
) {}
