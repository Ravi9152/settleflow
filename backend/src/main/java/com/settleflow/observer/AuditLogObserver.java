package com.settleflow.observer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Observer #1: Emits structured audit logs for financial and group events.
 */
@Component
public class AuditLogObserver implements DomainEventListener {
    private static final Logger log = LoggerFactory.getLogger("AUDIT");

    @Override
    public void onEvent(DomainEvent event) {
        log.info("event_type={} occurred_at={} payload={}", event.eventType(), event.occurredAt(), event);
    }
}
