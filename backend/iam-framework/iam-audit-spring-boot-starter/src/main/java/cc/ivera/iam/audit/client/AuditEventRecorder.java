package cc.ivera.iam.audit.client;

/**
 * Inbound port for recording unified audit events (spec §14.2.7).
 *
 * <p>Implementations append the event to the local {@code sys_outbox_event}
 * within the caller's active write transaction, so the audit trail commits or
 * rolls back atomically with the business mutation. Calling outside an active
 * write transaction fails closed.
 */
public interface AuditEventRecorder {

    void record(AuditEvent event);
}
