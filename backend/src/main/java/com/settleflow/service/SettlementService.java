package com.settleflow.service;

import com.settleflow.domain.*;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.exception.ApiException;
import com.settleflow.observer.DomainEvent;
import com.settleflow.observer.DomainEventPublisher;
import com.settleflow.repository.SettlementRepository;
import com.settleflow.repository.WalletTransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class SettlementService {
    private final GroupService groupService;
    private final WalletService walletService;
    private final SettlementRepository settlementRepository;
    private final WalletTransactionRepository walletTxRepository;
    private final DomainEventPublisher eventPublisher;

    public SettlementService(
            GroupService groupService,
            WalletService walletService,
            SettlementRepository settlementRepository,
            WalletTransactionRepository walletTxRepository,
            DomainEventPublisher eventPublisher) {
        this.groupService = groupService;
        this.walletService = walletService;
        this.settlementRepository = settlementRepository;
        this.walletTxRepository = walletTxRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Settles a debt in a group via the transactional wallet engine.
     * Enforces idempotency, pessimistic locking in sorted UUID order,
     * double-entry ledger recording, Redis cache invalidation, and notifications.
     */
    public SettlementDto settle(UUID groupId, UUID fromUserId, SettleRequest req, String idempotencyKey) {
        ExpenseGroup group = groupService.requireMembership(groupId, fromUserId);
        User toUser = group.getMembers().stream()
                .filter(u -> u.getId().equals(req.toUserId()))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("RECIPIENT_NOT_IN_GROUP", "Recipient must belong to the group"));

        User fromUser = group.getMembers().stream()
                .filter(u -> u.getId().equals(fromUserId))
                .findFirst()
                .orElseThrow();

        String desc = "Settlement in " + group.getName();
        java.util.concurrent.atomic.AtomicReference<Settlement> createdRef = new java.util.concurrent.atomic.AtomicReference<>();

        WalletTransactionResponse txRes = walletService.transferWithHook(
                fromUserId, req.toUserId(), req.amountPaise(), desc, idempotencyKey, TransactionType.SETTLEMENT,
                walletTx -> {
                    Settlement settlement = new Settlement(
                            UUID.randomUUID(), group, fromUser, toUser, req.amountPaise(), walletTx
                    );
                    settlementRepository.saveAndFlush(settlement);
                    createdRef.set(settlement);
                }
        );

        // If idempotent replay, return the existing settlement record without duplicating it
        if (txRes.replayed() || createdRef.get() == null) {
            List<Settlement> existing = settlementRepository.findAllByGroupIdWithUsers(groupId);
            return existing.stream()
                    .filter(s -> s.getWalletTransaction() != null
                            && s.getWalletTransaction().getId().equals(txRes.transactionId()))
                    .findFirst()
                    .map(this::toDto)
                    .orElse(new SettlementDto(
                            txRes.transactionId(), groupId,
                            fromUserId, fromUser.getName(),
                            toUser.getId(), toUser.getName(),
                            req.amountPaise(), txRes.transactionId(), txRes.createdAt()
                    ));
        }

        Settlement settlement = createdRef.get();

        // Observer Pattern: invalidates Redis cache + persists notifications + writes audit log
        eventPublisher.publish(new DomainEvent.SettlementCompletedEvent(
                group.getId(), group.getName(), settlement.getId(),
                fromUser.getId(), fromUser.getName(),
                toUser.getId(), toUser.getName(),
                req.amountPaise(), Instant.now()
        ));

        return toDto(settlement);
    }

    @Transactional(readOnly = true)
    public List<SettlementDto> listSettlements(UUID groupId, UUID callerId) {
        groupService.requireMembership(groupId, callerId);
        return settlementRepository.findAllByGroupIdWithUsers(groupId).stream()
                .map(this::toDto)
                .toList();
    }

    private SettlementDto toDto(Settlement s) {
        return new SettlementDto(
                s.getId(), s.getGroup().getId(),
                s.getFromUser().getId(), s.getFromUser().getName(),
                s.getToUser().getId(), s.getToUser().getName(),
                s.getAmountPaise(),
                s.getWalletTransaction() != null ? s.getWalletTransaction().getId() : null,
                s.getCreatedAt()
        );
    }
}
