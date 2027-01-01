package com.settleflow.observer;

/**
 * Observer interface. New side-effects (e.g. Email, Webhook, Slack alerts)
 * can be added as Spring components without touching core transaction services.
 */
public interface DomainEventListener {
    void onEvent(DomainEvent event);
}
