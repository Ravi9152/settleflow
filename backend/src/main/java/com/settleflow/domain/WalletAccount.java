package com.settleflow.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_accounts")
public class WalletAccount {
    @Id
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "balance_paise", nullable = false)
    private long balancePaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    /**
     * Optimistic locking guard. Concurrent updates to the same wallet account
     * increment version; stale writers receive OptimisticLockException.
     */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WalletAccount() {}

    public WalletAccount(UUID id, User user, long initialBalancePaise) {
        this.id = id;
        this.user = user;
        this.balancePaise = initialBalancePaise;
        this.currency = "INR";
        this.updatedAt = Instant.now();
    }

    public void credit(long amountPaise) {
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Credit amount must be positive");
        }
        this.balancePaise = Math.addExact(this.balancePaise, amountPaise);
        this.updatedAt = Instant.now();
    }

    public void debit(long amountPaise) {
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Debit amount must be positive");
        }
        if (this.balancePaise < amountPaise) {
            throw new IllegalStateException("Insufficient wallet balance");
        }
        this.balancePaise -= amountPaise;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public User getUser() { return user; }
    public long getBalancePaise() { return balancePaise; }
    public String getCurrency() { return currency; }
    public Long getVersion() { return version; }
    public Instant getUpdatedAt() { return updatedAt; }
}
