package com.settleflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.settleflow.domain.*;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.exception.ApiException;
import com.settleflow.observer.DomainEvent;
import com.settleflow.observer.DomainEventPublisher;
import com.settleflow.repository.LedgerEntryRepository;
import com.settleflow.repository.WalletAccountRepository;
import com.settleflow.repository.WalletTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Transactional Wallet Engine demonstrating production-grade concurrency controls:
 *
 * <ul>
 *   <li><b>Idempotency Keys:</b> Durably enforced via UNIQUE constraint on
 *       {@code wallet_transactions.idempotency_key} + SHA-256 request payload hash.
 *       Replayed keys return the exact original response with {@code replayed=true};
 *       mutated payloads with the same key return HTTP 422.</li>
 *   <li><b>Pessimistic Locking + Deadlock Prevention:</b> Transfers and settlements
 *       lock both sender and receiver wallets using {@code SELECT ... FOR UPDATE}
 *       in deterministic sorted {@code UUID} order, eliminating AB-BA deadlocks.</li>
 *   <li><b>Optimistic Locking with Bounded Retry:</b> Top-ups use JPA {@code @Version}
 *       with exponential backoff retry across isolated transactions.</li>
 *   <li><b>Immutable Double-Entry Ledger:</b> Every mutation appends immutable
 *       DEBIT / CREDIT rows with running {@code balance_after_paise}.</li>
 * </ul>
 */
@Service
public class WalletService {
    private static final Logger log = LoggerFactory.getLogger(WalletService.class);
    private static final int MAX_OPTIMISTIC_RETRIES = 4;

    private final WalletAccountRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerRepository;
    private final DomainEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public WalletService(
            WalletAccountRepository walletRepository,
            WalletTransactionRepository transactionRepository,
            LedgerEntryRepository ledgerRepository,
            DomainEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerRepository = ledgerRepository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(txManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public WalletDto getWalletByUserId(UUID userId) {
        WalletAccount wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> ApiException.notFound("Wallet not found for user"));
        return new WalletDto(
                wallet.getId(),
                wallet.getUser().getId(),
                wallet.getUser().getName(),
                wallet.getBalancePaise(),
                wallet.getCurrency(),
                wallet.getVersion(),
                wallet.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryDto> getRecentLedger(UUID userId, int limit) {
        WalletAccount wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> ApiException.notFound("Wallet not found"));
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return ledgerRepository.findRecentByWalletId(wallet.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(entry -> new LedgerEntryDto(
                        entry.getId(),
                        entry.getTransaction().getId(),
                        entry.getEntryType(),
                        entry.getTransaction().getTxType(),
                        entry.getAmountPaise(),
                        entry.getBalanceAfterPaise(),
                        entry.getCounterpartyName(),
                        entry.getDescription(),
                        entry.getCreatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public SystemInvariantDto getSystemInvariant() {
        List<WalletAccount> all = walletRepository.findAll();
        long sum = all.stream().mapToLong(WalletAccount::getBalancePaise).sum();
        boolean anyNeg = all.stream().anyMatch(w -> w.getBalancePaise() < 0);
        return new SystemInvariantDto(sum, all.size(), anyNeg);
    }

    /**
     * Wallet top-up using Optimistic Locking (@Version) with bounded retry
     * plus durable Idempotency-Key deduplication.
     */
    public WalletTransactionResponse topUp(UUID userId, TopUpRequest req, String idempotencyKey) {
        String key = validateIdempotencyKey(idempotencyKey);
        String desc = (req.description() == null || req.description().isBlank())
                ? "Wallet Top-Up"
                : req.description().trim();
        String requestHash = RequestHasher.sha256("TOP_UP|" + userId + "|" + req.amountPaise() + "|" + desc);

        // Fast-path idempotency check
        Optional<WalletTransactionResponse> existing = lookupExistingTransaction(key, requestHash);
        if (existing.isPresent()) {
            return existing.get();
        }

        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRIES; attempt++) {
            try {
                WalletTransactionResponse response = requiresNewTx.execute(status -> {
                    Optional<WalletTransactionResponse> replay = checkIdempotencyInTx(key, requestHash);
                    if (replay.isPresent()) {
                        return replay.get();
                    }

                    WalletAccount wallet = walletRepository.findByUserId(userId)
                            .orElseThrow(() -> ApiException.notFound("Wallet not found"));

                    wallet.credit(req.amountPaise());
                    walletRepository.saveAndFlush(wallet);

                    WalletTransaction tx = new WalletTransaction(
                            UUID.randomUUID(), key, requestHash,
                            TransactionType.TOP_UP, null, wallet,
                            req.amountPaise(), TransactionStatus.COMPLETED, desc
                    );
                    transactionRepository.save(tx);

                    LedgerEntry credit = new LedgerEntry(
                            UUID.randomUUID(), tx, wallet, EntryType.CREDIT,
                            req.amountPaise(), wallet.getBalancePaise(), "Bank / UPI", desc
                    );
                    ledgerRepository.save(credit);

                    WalletTransactionResponse result = new WalletTransactionResponse(
                            tx.getId(), tx.getTxType(), tx.getStatus(), key,
                            req.amountPaise(), null, "Bank / UPI",
                            userId, wallet.getUser().getName(),
                            wallet.getBalancePaise(), wallet.getVersion(),
                            desc, false, tx.getCreatedAt()
                    );
                    tx.setResponseJson(serialize(result));
                    transactionRepository.saveAndFlush(tx);
                    return result;
                });

                if (response != null && !response.replayed()) {
                    eventPublisher.publish(new DomainEvent.WalletTopUpEvent(
                            response.transactionId(), userId, response.toUserName(),
                            req.amountPaise(), response.callerBalanceAfterPaise(), Instant.now()
                    ));
                }
                return response;
            } catch (DataIntegrityViolationException ex) {
                // Concurrent duplicate idempotency key beat us to the UNIQUE insert
                return resolveDuplicateKeyRace(key, requestHash);
            } catch (ObjectOptimisticLockingFailureException ex) {
                log.warn("Optimistic lock retry {}/{} for user {} top-up", attempt, MAX_OPTIMISTIC_RETRIES, userId);
                if (attempt == MAX_OPTIMISTIC_RETRIES) {
                    throw ApiException.conflict("OPTIMISTIC_LOCK_EXHAUSTED",
                            "Too many concurrent updates on this wallet. Please retry.");
                }
                backoffSleep(attempt);
            }
        }
        throw ApiException.conflict("CONCURRENCY_CONFLICT", "Unable to complete top-up due to contention");
    }

    /**
     * P2P wallet transfer (also reused by group Settlements).
     * Uses Pessimistic Write Locking (SELECT ... FOR UPDATE) in deterministic
     * sorted UUID order to prevent deadlocks under 100+ concurrent opposing transfers.
     */
    public WalletTransactionResponse transfer(
            UUID fromUserId,
            UUID toUserId,
            long amountPaise,
            String description,
            String idempotencyKey,
            TransactionType txType) {
        return transferWithHook(fromUserId, toUserId, amountPaise, description, idempotencyKey, txType, null);
    }

    /**
     * Executes a P2P transfer and an optional hook inside the SAME ACID transaction.
     * Used by SettlementService so wallet debit/credit and Settlement row commit atomically.
     */
    public WalletTransactionResponse transferWithHook(
            UUID fromUserId,
            UUID toUserId,
            long amountPaise,
            String description,
            String idempotencyKey,
            TransactionType txType,
            java.util.function.Consumer<WalletTransaction> inTxHook) {

        String key = validateIdempotencyKey(idempotencyKey);
        if (fromUserId.equals(toUserId)) {
            throw ApiException.badRequest("SELF_TRANSFER", "Cannot transfer funds to your own wallet");
        }
        if (amountPaise <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Transfer amount must be positive");
        }

        String desc = (description == null || description.isBlank())
                ? (txType == TransactionType.SETTLEMENT ? "Group Debt Settlement" : "Wallet Transfer")
                : description.trim();
        String requestHash = RequestHasher.sha256(
                txType + "|" + fromUserId + "|" + toUserId + "|" + amountPaise + "|" + desc);

        // Fast-path idempotency check
        Optional<WalletTransactionResponse> existing = lookupExistingTransaction(key, requestHash);
        if (existing.isPresent()) {
            return existing.get();
        }

        try {
            WalletTransactionResponse response = requiresNewTx.execute(status -> {
                Optional<WalletTransactionResponse> replay = checkIdempotencyInTx(key, requestHash);
                if (replay.isPresent()) {
                    return replay.get();
                }

                // Deterministic Lock Ordering by userId UUID -> eliminates AB-BA deadlocks!
                UUID firstUserId = fromUserId.compareTo(toUserId) < 0 ? fromUserId : toUserId;
                UUID secondUserId = fromUserId.compareTo(toUserId) < 0 ? toUserId : fromUserId;

                WalletAccount firstLocked = walletRepository.findByUserIdForUpdate(firstUserId)
                        .orElseThrow(() -> ApiException.notFound("Wallet not found for user: " + firstUserId));
                WalletAccount secondLocked = walletRepository.findByUserIdForUpdate(secondUserId)
                        .orElseThrow(() -> ApiException.notFound("Wallet not found for user: " + secondUserId));

                WalletAccount fromWallet = firstUserId.equals(fromUserId) ? firstLocked : secondLocked;
                WalletAccount toWallet = firstUserId.equals(toUserId) ? firstLocked : secondLocked;

                if (fromWallet.getBalancePaise() < amountPaise) {
                    throw ApiException.badRequest("INSUFFICIENT_BALANCE",
                            String.format("Insufficient balance: available ₹%.2f, required ₹%.2f",
                                    fromWallet.getBalancePaise() / 100.0, amountPaise / 100.0));
                }

                fromWallet.debit(amountPaise);
                toWallet.credit(amountPaise);
                walletRepository.save(fromWallet);
                walletRepository.save(toWallet);
                walletRepository.flush();

                WalletTransaction tx = new WalletTransaction(
                        UUID.randomUUID(), key, requestHash,
                        txType, fromWallet, toWallet,
                        amountPaise, TransactionStatus.COMPLETED, desc
                );
                transactionRepository.save(tx);

                // Immutable double-entry ledger rows (DEBIT sender, CREDIT receiver)
                ledgerRepository.save(new LedgerEntry(
                        UUID.randomUUID(), tx, fromWallet, EntryType.DEBIT,
                        amountPaise, fromWallet.getBalancePaise(), toWallet.getUser().getName(), desc
                ));
                ledgerRepository.save(new LedgerEntry(
                        UUID.randomUUID(), tx, toWallet, EntryType.CREDIT,
                        amountPaise, toWallet.getBalancePaise(), fromWallet.getUser().getName(), desc
                ));

                WalletTransactionResponse result = new WalletTransactionResponse(
                        tx.getId(), tx.getTxType(), tx.getStatus(), key,
                        amountPaise, fromUserId, fromWallet.getUser().getName(),
                        toUserId, toWallet.getUser().getName(),
                        fromWallet.getBalancePaise(), fromWallet.getVersion(),
                        desc, false, tx.getCreatedAt()
                );
                tx.setResponseJson(serialize(result));
                transactionRepository.saveAndFlush(tx);

                // Persist linked domain records (e.g. Settlement) inside the exact same ACID transaction
                if (inTxHook != null) {
                    inTxHook.accept(tx);
                }
                return result;
            });

            if (response != null && !response.replayed() && txType == TransactionType.TRANSFER) {
                eventPublisher.publish(new DomainEvent.WalletTransferEvent(
                        response.transactionId(),
                        response.fromUserId(), response.fromUserName(),
                        response.toUserId(), response.toUserName(),
                        response.amountPaise(), response.description(),
                        Instant.now()
                ));
            }
            return response;
        } catch (DataIntegrityViolationException ex) {
            return resolveDuplicateKeyRace(key, requestHash);
        }
    }

    private Optional<WalletTransactionResponse> lookupExistingTransaction(String key, String requestHash) {
        return requiresNewTx.execute(status -> checkIdempotencyInTx(key, requestHash));
    }

    private Optional<WalletTransactionResponse> checkIdempotencyInTx(String key, String requestHash) {
        Optional<WalletTransaction> found = transactionRepository.findByIdempotencyKey(key);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        WalletTransaction tx = found.get();
        if (!tx.getRequestHash().equals(requestHash)) {
            throw ApiException.unprocessable("IDEMPOTENCY_KEY_PAYLOAD_MISMATCH",
                    "Idempotency-Key was already used with a different request payload");
        }
        return Optional.of(deserializeReplay(tx));
    }

    private WalletTransactionResponse resolveDuplicateKeyRace(String key, String requestHash) {
        // Brief pause in case winning transaction is flushing
        for (int i = 0; i < 5; i++) {
            Optional<WalletTransactionResponse> existing = lookupExistingTransaction(key, requestHash);
            if (existing.isPresent()) {
                return existing.get();
            }
            backoffSleep(i + 1);
        }
        throw ApiException.conflict("IDEMPOTENCY_IN_PROGRESS",
                "Duplicate request with same Idempotency-Key is currently processing");
    }

    private WalletTransactionResponse deserializeReplay(WalletTransaction tx) {
        try {
            WalletTransactionResponse original =
                    objectMapper.readValue(tx.getResponseJson(), WalletTransactionResponse.class);
            return new WalletTransactionResponse(
                    original.transactionId(), original.txType(), original.status(),
                    original.idempotencyKey(), original.amountPaise(),
                    original.fromUserId(), original.fromUserName(),
                    original.toUserId(), original.toUserName(),
                    original.callerBalanceAfterPaise(), original.callerWalletVersion(),
                    original.description(), true, original.createdAt()
            );
        } catch (Exception e) {
            throw ApiException.conflict("REPLAY_READ_ERROR", "Unable to replay previous transaction response");
        }
    }

    private String validateIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw ApiException.badRequest("MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required for wallet mutations");
        }
        String trimmed = key.trim();
        if (trimmed.length() > 128) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must be at most 128 characters");
        }
        return trimmed;
    }

    private String serialize(WalletTransactionResponse res) {
        try {
            return objectMapper.writeValueAsString(res);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize transaction response", e);
        }
    }

    private void backoffSleep(int attempt) {
        try {
            Thread.sleep(15L * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
