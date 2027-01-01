package com.settleflow.observer;

import java.time.Instant;

/**
 * Marker sealed interface for all domain events emitted by SettleFlow services.
 */
public sealed interface DomainEvent permits
        DomainEvent.ExpenseCreatedEvent,
        DomainEvent.SettlementCompletedEvent,
        DomainEvent.WalletTransferEvent,
        DomainEvent.WalletTopUpEvent {

    Instant occurredAt();
    String eventType();

    record ExpenseCreatedEvent(
            java.util.UUID groupId,
            String groupName,
            java.util.UUID expenseId,
            java.util.UUID paidByUserId,
            String paidByName,
            String description,
            long totalAmountPaise,
            java.util.List<java.util.UUID> participantIds,
            Instant occurredAt
    ) implements DomainEvent {
        @Override
        public String eventType() { return "EXPENSE_CREATED"; }
    }

    record SettlementCompletedEvent(
            java.util.UUID groupId,
            String groupName,
            java.util.UUID settlementId,
            java.util.UUID fromUserId,
            String fromUserName,
            java.util.UUID toUserId,
            String toUserName,
            long amountPaise,
            Instant occurredAt
    ) implements DomainEvent {
        @Override
        public String eventType() { return "SETTLEMENT_COMPLETED"; }
    }

    record WalletTransferEvent(
            java.util.UUID transactionId,
            java.util.UUID fromUserId,
            String fromUserName,
            java.util.UUID toUserId,
            String toUserName,
            long amountPaise,
            String description,
            Instant occurredAt
    ) implements DomainEvent {
        @Override
        public String eventType() { return "WALLET_TRANSFER"; }
    }

    record WalletTopUpEvent(
            java.util.UUID transactionId,
            java.util.UUID userId,
            String userName,
            long amountPaise,
            long newBalancePaise,
            Instant occurredAt
    ) implements DomainEvent {
        @Override
        public String eventType() { return "WALLET_TOP_UP"; }
    }
}
