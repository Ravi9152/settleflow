package com.settleflow.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_transactions")
public class WalletTransaction {
    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "tx_type", nullable = false, length = 24)
    private TransactionType txType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_wallet_id")
    private WalletAccount fromWallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_wallet_id")
    private WalletAccount toWallet;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransactionStatus status;

    @Column(length = 255)
    private String description;

    @Column(name = "response_json", columnDefinition = "TEXT")
    private String responseJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WalletTransaction() {}

    public WalletTransaction(
            UUID id,
            String idempotencyKey,
            String requestHash,
            TransactionType txType,
            WalletAccount fromWallet,
            WalletAccount toWallet,
            long amountPaise,
            TransactionStatus status,
            String description) {
        this.id = id;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.txType = txType;
        this.fromWallet = fromWallet;
        this.toWallet = toWallet;
        this.amountPaise = amountPaise;
        this.status = status;
        this.description = description;
        this.createdAt = Instant.now();
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
    }

    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public TransactionType getTxType() { return txType; }
    public WalletAccount getFromWallet() { return fromWallet; }
    public WalletAccount getToWallet() { return toWallet; }
    public long getAmountPaise() { return amountPaise; }
    public TransactionStatus getStatus() { return status; }
    public String getDescription() { return description; }
    public String getResponseJson() { return responseJson; }
    public Instant getCreatedAt() { return createdAt; }
}
