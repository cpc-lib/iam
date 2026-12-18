package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;

/**
 * Pluggable delivery port for external notification channels (Email/SMS/IM/Webhook) (DEF-177 ①).
 */
public interface NotificationChannelDispatcher {

    DeliveryResult dispatch(NotificationMessage message, NotificationChannelConfig channelConfig);

    record DeliveryResult(String status, String detail) {
        public static DeliveryResult delivered(String detail) {
            return new DeliveryResult("DELIVERED", detail);
        }

        public static DeliveryResult skipped(String detail) {
            return new DeliveryResult("SKIPPED", detail);
        }

        public static DeliveryResult failed(String detail) {
            return new DeliveryResult("FAILED", detail);
        }
    }
}
