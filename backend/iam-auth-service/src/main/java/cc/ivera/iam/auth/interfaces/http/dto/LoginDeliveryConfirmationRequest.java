package cc.ivera.iam.auth.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import jakarta.validation.constraints.Positive;

public record LoginDeliveryConfirmationRequest(
        @Positive @NumericLong long sessionId) {
}
