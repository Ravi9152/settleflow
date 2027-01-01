package com.settleflow.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlements")
public class Settlement {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private ExpenseGroup group;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_user_id", nullable = false)
    private User fromUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_user_id", nullable = false)
    private User toUser;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "wallet_transaction_id")
    private WalletTransaction walletTransaction;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Settlement() {}

    public Settlement(UUID id, ExpenseGroup group, User fromUser, User toUser, long amountPaise, WalletTransaction walletTransaction) {
        this.id = id;
        this.group = group;
        this.fromUser = fromUser;
        this.toUser = toUser;
        this.amountPaise = amountPaise;
        this.walletTransaction = walletTransaction;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public ExpenseGroup getGroup() { return group; }
    public User getFromUser() { return fromUser; }
    public User getToUser() { return toUser; }
    public long getAmountPaise() { return amountPaise; }
    public WalletTransaction getWalletTransaction() { return walletTransaction; }
    public Instant getCreatedAt() { return createdAt; }
}
