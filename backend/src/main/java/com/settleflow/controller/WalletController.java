package com.settleflow.controller;

import com.settleflow.domain.TransactionType;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.security.CurrentUser;
import com.settleflow.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/wallets")
@Tag(name = "Transactional Wallet Engine")
public class WalletController {
    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get authenticated user's wallet balance and optimistic lock version")
    public WalletDto myWallet(@AuthenticationPrincipal CurrentUser user) {
        return walletService.getWalletByUserId(user.id());
    }

    @GetMapping("/me/ledger")
    @Operation(summary = "Get immutable double-entry ledger history for authenticated user")
    public List<LedgerEntryDto> myLedger(
            @AuthenticationPrincipal CurrentUser user,
            @RequestParam(defaultValue = "40") int limit) {
        return walletService.getRecentLedger(user.id(), limit);
    }

    @GetMapping("/system/invariant")
    @Operation(summary = "Demo/benchmark reconciliation check (restrict to ADMIN role in production)")
    public SystemInvariantDto systemInvariant() {
        return walletService.getSystemInvariant();
    }

    @PostMapping("/top-up")
    @Operation(summary = "Idempotent wallet top-up guarded by Optimistic Locking (@Version) with retries")
    public ResponseEntity<WalletTransactionResponse> topUp(
            @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = "Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TopUpRequest req) {
        WalletTransactionResponse res = walletService.topUp(user.id(), req, idempotencyKey);
        return ResponseEntity.ok()
                .header("X-Idempotency-Replay", String.valueOf(res.replayed()))
                .body(res);
    }

    @PostMapping("/transfer")
    @Operation(summary = "Idempotent P2P wallet transfer guarded by sorted-UUID Pessimistic Locking (SELECT FOR UPDATE)")
    public ResponseEntity<WalletTransactionResponse> transfer(
            @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = "Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest req) {
        WalletTransactionResponse res = walletService.transfer(
                user.id(), req.toUserId(), req.amountPaise(), req.description(),
                idempotencyKey, TransactionType.TRANSFER
        );
        return ResponseEntity.ok()
                .header("X-Idempotency-Replay", String.valueOf(res.replayed()))
                .body(res);
    }
}
