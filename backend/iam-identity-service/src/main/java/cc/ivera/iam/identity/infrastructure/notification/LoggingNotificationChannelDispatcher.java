package cc.ivera.iam.identity.infrastructure.notification;

import cc.ivera.iam.identity.application.port.out.NotificationChannelDispatcher;
import cc.ivera.iam.identity.domain.model.NotificationChannelConfig;
import cc.ivera.iam.identity.domain.model.NotificationMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default pluggable notification channel dispatcher (DEF-177 ①).
 * External channels without an endpoint are honestly marked SKIPPED rather than faking delivery.
 */
public class LoggingNotificationChannelDispatcher implements NotificationChannelDispatcher {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationChannelDispatcher.class);

    @Override
    public DeliveryResult dispatch(NotificationMessage message, NotificationChannelConfig channelConfig) {
        if (channelConfig == null || !channelConfig.enabled()) {
            return DeliveryResult.skipped("channel disabled");
        }
        if (!"IN_APP".equals(channelConfig.channelType())) {
            // DEF-193 Fail-Closed honesty: logging fallback must NEVER fake DELIVERED for external channels.
            log.warn("External notification channel {} has no transport adapter bound; marking SKIPPED (tenantId={}, id={})",
                    channelConfig.channelType(), message.tenantId(), message.id());
            return DeliveryResult.skipped("UNCONFIGURED_DISPATCHER: no external transport adapter bound for "
                    + channelConfig.channelType());
        }
        log.info("In-app notification dispatched: tenantId={}, recipientUserId={}, category={}, severity={}, id={}",
                message.tenantId(),
                message.recipientUserId(),
                message.category(),
                message.severity(),
                message.id());
        return DeliveryResult.delivered("dispatched via IN_APP");
    }
}
