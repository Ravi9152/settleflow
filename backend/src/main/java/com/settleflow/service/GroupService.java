package com.settleflow.service;

import com.settleflow.algorithm.MinCashFlowService;
import com.settleflow.algorithm.MinCashFlowService.DebtEdge;
import com.settleflow.algorithm.MinCashFlowService.SimplificationResult;
import com.settleflow.cache.GroupCacheService;
import com.settleflow.domain.*;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.exception.ApiException;
import com.settleflow.repository.ExpenseGroupRepository;
import com.settleflow.repository.ExpenseRepository;
import com.settleflow.repository.SettlementRepository;
import com.settleflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class GroupService {
    private final ExpenseGroupRepository groupRepository;
    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;
    private final UserRepository userRepository;
    private final MinCashFlowService minCashFlowService;
    private final GroupCacheService groupCacheService;

    public GroupService(
            ExpenseGroupRepository groupRepository,
            ExpenseRepository expenseRepository,
            SettlementRepository settlementRepository,
            UserRepository userRepository,
            MinCashFlowService minCashFlowService,
            GroupCacheService groupCacheService) {
        this.groupRepository = groupRepository;
        this.expenseRepository = expenseRepository;
        this.settlementRepository = settlementRepository;
        this.userRepository = userRepository;
        this.minCashFlowService = minCashFlowService;
        this.groupCacheService = groupCacheService;
    }

    @Transactional
    public GroupSummaryDto createGroup(UUID creatorId, CreateGroupRequest req) {
        User creator = userRepository.findById(creatorId)
                .orElseThrow(() -> ApiException.notFound("Creator not found"));

        Set<UUID> allMemberIds = new LinkedHashSet<>(req.memberIds());
        allMemberIds.add(creatorId);

        List<User> members = userRepository.findAllById(allMemberIds);
        if (members.size() != allMemberIds.size()) {
            throw ApiException.badRequest("INVALID_MEMBER", "One or more member IDs do not exist");
        }

        ExpenseGroup group = new ExpenseGroup(
                UUID.randomUUID(),
                req.name().trim(),
                req.description() != null ? req.description().trim() : null,
                creator,
                new HashSet<>(members)
        );
        groupRepository.save(group);

        return new GroupSummaryDto(
                group.getId(), group.getName(), group.getDescription(),
                members.size(), 0, 0L,
                members.stream().sorted(Comparator.comparing(User::getName)).map(AuthService::toDto).toList(),
                group.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryDto> listMyGroups(UUID userId) {
        List<ExpenseGroup> groups = groupRepository.findAllByMemberId(userId);
        if (groups.isEmpty()) {
            return List.of();
        }
        List<UUID> groupIds = groups.stream().map(ExpenseGroup::getId).toList();
        Map<UUID, List<Expense>> expensesByGroup = expenseRepository.findAllByGroupIdsWithDetails(groupIds)
                .stream()
                .collect(java.util.stream.Collectors.groupingBy(e -> e.getGroup().getId()));
        Map<UUID, List<Settlement>> settlementsByGroup = settlementRepository.findAllByGroupIdsWithUsers(groupIds)
                .stream()
                .collect(java.util.stream.Collectors.groupingBy(s -> s.getGroup().getId()));

        return groups.stream().map(group -> {
            List<Expense> expenses = expensesByGroup.getOrDefault(group.getId(), List.of());
            List<Settlement> settlements = settlementsByGroup.getOrDefault(group.getId(), List.of());
            Map<UUID, Long> net = computeNetBalances(group, expenses, settlements);
            return new GroupSummaryDto(
                    group.getId(), group.getName(), group.getDescription(),
                    group.getMembers().size(),
                    expenses.size(),
                    net.getOrDefault(userId, 0L),
                    group.getMembers().stream().sorted(Comparator.comparing(User::getName)).map(AuthService::toDto).toList(),
                    group.getCreatedAt()
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public GroupDebtsResponse getSimplifiedDebts(UUID groupId, UUID callerId) {
        ExpenseGroup group = requireMembership(groupId, callerId);

        // Cache-aside lookup in Redis
        String cacheKey = groupCacheService.debtsKey(groupId);
        Optional<GroupDebtsResponse> cached = groupCacheService.get(cacheKey, GroupDebtsResponse.class);
        if (cached.isPresent()) {
            GroupDebtsResponse c = cached.get();
            return new GroupDebtsResponse(
                    c.groupId(), c.groupName(), c.memberBalances(),
                    c.rawEdges(), c.simplifiedEdges(),
                    c.rawTransactionCount(), c.simplifiedTransactionCount(),
                    c.transactionsSaved(), c.reductionPercent(),
                    true, c.computedAt()
            );
        }

        List<Expense> expenses = expenseRepository.findAllByGroupIdWithDetails(groupId);
        List<Settlement> settlements = settlementRepository.findAllByGroupIdWithUsers(groupId);

        Map<UUID, User> userMap = new HashMap<>();
        for (User u : group.getMembers()) {
            userMap.put(u.getId(), u);
        }

        // Build raw directed edges from expenses & completed settlements
        List<DebtEdge> rawEdges = new ArrayList<>();
        for (Expense expense : expenses) {
            UUID paidBy = expense.getPaidBy().getId();
            for (ExpenseSplit split : expense.getSplits()) {
                UUID debtor = split.getUser().getId();
                if (!debtor.equals(paidBy) && split.getOwedAmountPaise() > 0) {
                    rawEdges.add(new DebtEdge(debtor, paidBy, split.getOwedAmountPaise()));
                }
            }
        }
        for (Settlement s : settlements) {
            // Settlement fromUser -> toUser reduces debt fromUser owes toUser,
            // mathematically equivalent to adding reverse edge toUser -> fromUser.
            rawEdges.add(new DebtEdge(s.getToUser().getId(), s.getFromUser().getId(), s.getAmountPaise()));
        }

        SimplificationResult result = minCashFlowService.simplify(rawEdges);
        Map<UUID, Long> net = computeNetBalances(group, expenses, settlements);

        List<MemberBalanceDto> memberBalances = group.getMembers().stream()
                .sorted(Comparator.comparing(User::getName))
                .map(u -> new MemberBalanceDto(
                        u.getId(), u.getName(), u.getAvatarInitials(), net.getOrDefault(u.getId(), 0L)))
                .toList();

        List<NamedDebtEdgeDto> namedRaw = result.rawEdges().stream()
                .map(e -> new NamedDebtEdgeDto(
                        e.fromUserId(), userName(userMap, e.fromUserId()),
                        e.toUserId(), userName(userMap, e.toUserId()),
                        e.amountPaise()))
                .toList();

        List<NamedDebtEdgeDto> namedSimplified = result.simplifiedEdges().stream()
                .map(e -> new NamedDebtEdgeDto(
                        e.fromUserId(), userName(userMap, e.fromUserId()),
                        e.toUserId(), userName(userMap, e.toUserId()),
                        e.amountPaise()))
                .toList();

        GroupDebtsResponse response = new GroupDebtsResponse(
                group.getId(), group.getName(), memberBalances,
                namedRaw, namedSimplified,
                result.rawTransactionCount(), result.simplifiedTransactionCount(),
                result.transactionsSaved(), result.reductionPercent(),
                false, Instant.now()
        );

        groupCacheService.put(cacheKey, response);
        return response;
    }

    @Transactional(readOnly = true)
    public ExpenseGroup requireMembership(UUID groupId, UUID userId) {
        ExpenseGroup group = groupRepository.findByIdWithMembers(groupId)
                .orElseThrow(() -> ApiException.notFound("Group not found"));
        boolean isMember = group.getMembers().stream().anyMatch(m -> m.getId().equals(userId));
        if (!isMember) {
            throw ApiException.forbidden("You are not a member of this group");
        }
        return group;
    }

    private Map<UUID, Long> computeNetBalances(
            ExpenseGroup group, List<Expense> expenses, List<Settlement> settlements) {
        Map<UUID, Long> net = new HashMap<>();
        for (User u : group.getMembers()) {
            net.put(u.getId(), 0L);
        }
        for (Expense e : expenses) {
            net.merge(e.getPaidBy().getId(), e.getTotalAmountPaise(), Long::sum);
            for (ExpenseSplit s : e.getSplits()) {
                net.merge(s.getUser().getId(), -s.getOwedAmountPaise(), Long::sum);
            }
        }
        for (Settlement s : settlements) {
            net.merge(s.getFromUser().getId(), s.getAmountPaise(), Long::sum);
            net.merge(s.getToUser().getId(), -s.getAmountPaise(), Long::sum);
        }
        return net;
    }

    private String userName(Map<UUID, User> map, UUID id) {
        User u = map.get(id);
        return u != null ? u.getName() : "Unknown";
    }
}
