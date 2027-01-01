package com.settleflow.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private WalletTransaction transaction;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private WalletAccount wallet;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 8)
    private EntryType entryType;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "balance_after_paise", nullable = false)
    private long balanceAfterPaise;

    @Column(name = "counterparty_name", length = 100)
    private String counterpartyName;

    @Column(length = 255)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {}

    public LedgerEntry(
            UUID id,
            WalletTransaction transaction,
            WalletAccount wallet,
            EntryType entryType,
            long amountPaise,
            long balanceAfterPaise,
            String counterpartyName,
            String description) {
        this.id = id;
        this.transaction = transaction;
        this.wallet = wallet;
        this.entryType = entryType;
        this.amountPaise = amountPaise;
        this.balanceAfterPaise = balanceAfterPaise;
        this.counterpartyName = counterpartyName;
        this.description = description;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public WalletTransaction getTransaction() { return transaction; }
    public WalletAccount getWallet() { return wallet; }
    public EntryType getEntryType() { return entryType; }
    public long getAmountPaise() { return amountPaise; }
    public long getBalanceAfterPaise() { return balanceAfterPaise; }
    public String getCounterpartyName() { return counterpartyName; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
