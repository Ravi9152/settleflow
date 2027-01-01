package com.settleflow.controller;

import com.settleflow.dto.ApiDtos.*;
import com.settleflow.security.CurrentUser;
import com.settleflow.service.ExpenseService;
import com.settleflow.service.GroupService;
import com.settleflow.service.SettlementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/groups")
@Tag(name = "Groups, Expenses & Min-Cash-Flow Debts")
public class GroupController {
    private final GroupService groupService;
    private final ExpenseService expenseService;
    private final SettlementService settlementService;

    public GroupController(
            GroupService groupService,
            ExpenseService expenseService,
            SettlementService settlementService) {
        this.groupService = groupService;
        this.expenseService = expenseService;
        this.settlementService = settlementService;
    }

    @GetMapping
    public List<GroupSummaryDto> listGroups(@AuthenticationPrincipal CurrentUser user) {
        return groupService.listMyGroups(user.id());
    }

    @PostMapping
    public ResponseEntity<GroupSummaryDto> createGroup(
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody CreateGroupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.createGroup(user.id(), req));
    }

    @GetMapping("/{groupId}/expenses")
    public List<ExpenseDto> listExpenses(
            @PathVariable UUID groupId,
            @AuthenticationPrincipal CurrentUser user) {
        return expenseService.listExpenses(groupId, user.id());
    }

    @PostMapping("/{groupId}/expenses")
    @Operation(summary = "Add an expense using Strategy Pattern (EQUAL / EXACT / PERCENTAGE)")
    public ResponseEntity<ExpenseDto> createExpense(
            @PathVariable UUID groupId,
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody CreateExpenseRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(expenseService.createExpense(groupId, user.id(), req));
    }

    @GetMapping("/{groupId}/debts")
    @Operation(summary = "Compute raw vs Min-Cash-Flow simplified debts (Redis cache-aside, X-Cache header)")
    public ResponseEntity<GroupDebtsResponse> getSimplifiedDebts(
            @PathVariable UUID groupId,
            @AuthenticationPrincipal CurrentUser user) {
        GroupDebtsResponse res = groupService.getSimplifiedDebts(groupId, user.id());
        return ResponseEntity.ok()
                .header("X-Cache", res.cacheHit() ? "HIT" : "MISS")
                .body(res);
    }

    @GetMapping("/{groupId}/settlements")
    public List<SettlementDto> listSettlements(
            @PathVariable UUID groupId,
            @AuthenticationPrincipal CurrentUser user) {
        return settlementService.listSettlements(groupId, user.id());
    }

    @PostMapping("/{groupId}/settle")
    @Operation(summary = "Settle a group debt atomically via Wallet Engine with Idempotency-Key")
    public SettlementDto settle(
            @PathVariable UUID groupId,
            @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = "Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody SettleRequest req) {
        return settlementService.settle(groupId, user.id(), req, idempotencyKey);
    }
}
