package com.settleflow.observer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Subject / Publisher in the Observer Pattern.
 * Broadcasts domain events to all registered DomainEventListener beans.
 */
@Component
public class DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(DomainEventPublisher.class);
    private final List<DomainEventListener> listeners;

    public DomainEventPublisher(List<DomainEventListener> listeners) {
        this.listeners = listeners;
    }

    public void publish(DomainEvent event) {
        for (DomainEventListener listener : listeners) {
            try {
                listener.onEvent(event);
            } catch (Exception ex) {
                log.warn("Observer {} failed while handling {}: {}",
                        listener.getClass().getSimpleName(), event.eventType(), ex.getMessage());
            }
        }
    }
}
