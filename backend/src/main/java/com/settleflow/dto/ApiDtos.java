package com.settleflow.dto;

import com.settleflow.domain.EntryType;
import com.settleflow.domain.SplitType;
import com.settleflow.domain.TransactionStatus;
import com.settleflow.domain.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ApiDtos {
    private ApiDtos() {}

    // ---- Auth & User ----
    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 100) String name,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 100) String password
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record UserDto(
            UUID id,
            String name,
            String email,
            String avatarInitials
    ) {}

    public record AuthResponse(
            String token,
            UserDto user
    ) {}

    // ---- Wallet & Ledger ----
    public record WalletDto(
            UUID walletId,
            UUID userId,
            String userName,
            long balancePaise,
            String currency,
            Long version,
            Instant updatedAt
    ) {}

    public record TopUpRequest(
            @Min(100) @Max(100_000_000) long amountPaise,
            @Size(max = 200) String description
    ) {}

    public record TransferRequest(
            @NotNull UUID toUserId,
            @Min(1) @Max(100_000_000) long amountPaise,
            @Size(max = 200) String description
    ) {}

    public record WalletTransactionResponse(
            UUID transactionId,
            TransactionType txType,
            TransactionStatus status,
            String idempotencyKey,
            long amountPaise,
            UUID fromUserId,
            String fromUserName,
            UUID toUserId,
            String toUserName,
            long callerBalanceAfterPaise,
            Long callerWalletVersion,
            String description,
            boolean replayed,
            Instant createdAt
    ) {}

    public record LedgerEntryDto(
            UUID id,
            UUID transactionId,
            EntryType entryType,
            TransactionType txType,
            long amountPaise,
            long balanceAfterPaise,
            String counterpartyName,
            String description,
            Instant createdAt
    ) {}

    public record SystemInvariantDto(
            long totalWalletBalancesPaise,
            int totalWallets,
            boolean anyNegativeBalance
    ) {}

    // ---- Groups, Expenses, Debts & Settlements ----
    public record CreateGroupRequest(
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 255) String description,
            @NotEmpty List<UUID> memberIds
    ) {}

    public record GroupSummaryDto(
            UUID id,
            String name,
            String description,
            int memberCount,
            int expenseCount,
            long yourNetBalancePaise,
            List<UserDto> members,
            Instant createdAt
    ) {}

    public record SplitInputDto(
            @NotNull UUID userId,
            Long exactAmountPaise,
            BigDecimal percentage
    ) {}

    public record CreateExpenseRequest(
            @NotNull UUID paidByUserId,
            @NotBlank @Size(min = 1, max = 200) String description,
            @Min(1) @Max(100_000_000) long totalAmountPaise,
            @NotNull SplitType splitType,
            @NotEmpty @Valid List<SplitInputDto> participants
    ) {}

    public record ExpenseSplitDto(
            UUID userId,
            String userName,
            long owedAmountPaise,
            BigDecimal percentage
    ) {}

    public record ExpenseDto(
            UUID id,
            UUID groupId,
            UUID paidByUserId,
            String paidByName,
            String description,
            long totalAmountPaise,
            SplitType splitType,
            List<ExpenseSplitDto> splits,
            Instant createdAt
    ) {}

    public record MemberBalanceDto(
            UUID userId,
            String name,
            String avatarInitials,
            long netBalancePaise
    ) {}

    public record NamedDebtEdgeDto(
            UUID fromUserId,
            String fromUserName,
            UUID toUserId,
            String toUserName,
            long amountPaise
    ) {}

    public record GroupDebtsResponse(
            UUID groupId,
            String groupName,
            List<MemberBalanceDto> memberBalances,
            List<NamedDebtEdgeDto> rawEdges,
            List<NamedDebtEdgeDto> simplifiedEdges,
            int rawTransactionCount,
            int simplifiedTransactionCount,
            int transactionsSaved,
            double reductionPercent,
            boolean cacheHit,
            Instant computedAt
    ) {}

    public record SettleRequest(
            @NotNull UUID toUserId,
            @Min(1) @Max(100_000_000) long amountPaise
    ) {}

    public record SettlementDto(
            UUID id,
            UUID groupId,
            UUID fromUserId,
            String fromUserName,
            UUID toUserId,
            String toUserName,
            long amountPaise,
            UUID walletTransactionId,
            Instant createdAt
    ) {}

    public record NotificationDto(
            UUID id,
            String eventType,
            String title,
            String message,
            boolean read,
            Instant createdAt
    ) {}
}
