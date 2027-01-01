package com.settleflow.observer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * Subject / Publisher in the Observer Pattern.
 * When called inside an active Spring transaction, defers notification until
 * AFTER_COMMIT so rolled-back transactions never emit ghost audit logs,
 * user notifications, or premature Redis cache evictions.
 */
@Component
public class DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(DomainEventPublisher.class);
    private final List<DomainEventListener> listeners;

    public DomainEventPublisher(List<DomainEventListener> listeners) {
        this.listeners = listeners;
    }

    public void publish(DomainEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(event);
                }
            });
            return;
        }
        dispatch(event);
    }

    private void dispatch(DomainEvent event) {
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
