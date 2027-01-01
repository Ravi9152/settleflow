package com.settleflow.observer;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ObserverPatternTest {

    @Test
    void publisherNotifiesAllObserversAndIsolatesFailures() {
        AtomicInteger observerCalls = new AtomicInteger(0);

        DomainEventListener failing = event -> {
            throw new RuntimeException("Simulated downstream failure");
        };
        DomainEventListener healthy1 = event -> observerCalls.incrementAndGet();
        DomainEventListener healthy2 = event -> observerCalls.incrementAndGet();

        DomainEventPublisher publisher = new DomainEventPublisher(List.of(failing, healthy1, healthy2));

        DomainEvent.ExpenseCreatedEvent event = new DomainEvent.ExpenseCreatedEvent(
                UUID.randomUUID(), "Goa Trip", UUID.randomUUID(),
                UUID.randomUUID(), "Aarav", "Dinner", 50000L,
                List.of(UUID.randomUUID()), Instant.now()
        );

        publisher.publish(event);
        assertThat(observerCalls.get()).isEqualTo(2);
    }
}
