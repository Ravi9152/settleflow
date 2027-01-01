package com.settleflow.service;

import com.settleflow.domain.*;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.exception.ApiException;
import com.settleflow.observer.DomainEvent;
import com.settleflow.observer.DomainEventPublisher;
import com.settleflow.repository.ExpenseRepository;
import com.settleflow.split.strategy.ComputedSplit;
import com.settleflow.split.strategy.SplitParticipantInput;
import com.settleflow.split.strategy.SplitStrategy;
import com.settleflow.split.strategy.SplitStrategyFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class ExpenseService {
    private final ExpenseRepository expenseRepository;
    private final GroupService groupService;
    private final SplitStrategyFactory splitStrategyFactory;
    private final DomainEventPublisher eventPublisher;

    public ExpenseService(
            ExpenseRepository expenseRepository,
            GroupService groupService,
            SplitStrategyFactory splitStrategyFactory,
            DomainEventPublisher eventPublisher) {
        this.expenseRepository = expenseRepository;
        this.groupService = groupService;
        this.splitStrategyFactory = splitStrategyFactory;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ExpenseDto createExpense(UUID groupId, UUID callerId, CreateExpenseRequest req) {
        ExpenseGroup group = groupService.requireMembership(groupId, callerId);

        Map<UUID, User> membersById = new HashMap<>();
        for (User m : group.getMembers()) {
            membersById.put(m.getId(), m);
        }

        User paidBy = membersById.get(req.paidByUserId());
        if (paidBy == null) {
            throw ApiException.badRequest("PAYER_NOT_IN_GROUP", "Payer must be a member of the group");
        }

        for (SplitInputDto p : req.participants()) {
            if (!membersById.containsKey(p.userId())) {
                throw ApiException.badRequest("PARTICIPANT_NOT_IN_GROUP",
                        "Participant is not a member of this group: " + p.userId());
            }
        }

        // Strategy Pattern: delegate exact split math to selected strategy bean
        SplitStrategy strategy = splitStrategyFactory.getStrategy(req.splitType());
        List<SplitParticipantInput> inputs = req.participants().stream()
                .map(p -> new SplitParticipantInput(p.userId(), p.exactAmountPaise(), p.percentage()))
                .toList();
        List<ComputedSplit> computed = strategy.calculateSplits(req.totalAmountPaise(), inputs);

        Expense expense = new Expense(
                UUID.randomUUID(), group, paidBy,
                req.description().trim(), req.totalAmountPaise(), req.splitType()
        );

        for (ComputedSplit cs : computed) {
            User participant = membersById.get(cs.userId());
            expense.addSplit(new ExpenseSplit(
                    UUID.randomUUID(), expense, participant, cs.owedAmountPaise(), cs.percentage()
            ));
        }

        expenseRepository.saveAndFlush(expense);

        // Observer Pattern: triggers Redis cache invalidation + notifications + audit log
        eventPublisher.publish(new DomainEvent.ExpenseCreatedEvent(
                group.getId(), group.getName(), expense.getId(),
                paidBy.getId(), paidBy.getName(),
                expense.getDescription(), expense.getTotalAmountPaise(),
                computed.stream().map(ComputedSplit::userId).toList(),
                Instant.now()
        ));

        return toDto(expense);
    }

    @Transactional(readOnly = true)
    public List<ExpenseDto> listExpenses(UUID groupId, UUID callerId) {
        groupService.requireMembership(groupId, callerId);
        return expenseRepository.findAllByGroupIdWithDetails(groupId).stream()
                .map(this::toDto)
                .toList();
    }

    private ExpenseDto toDto(Expense e) {
        List<ExpenseSplitDto> splitDtos = e.getSplits().stream()
                .sorted(Comparator.comparing(s -> s.getUser().getName()))
                .map(s -> new ExpenseSplitDto(
                        s.getUser().getId(),
                        s.getUser().getName(),
                        s.getOwedAmountPaise(),
                        s.getPercentage()
                ))
                .toList();
        return new ExpenseDto(
                e.getId(), e.getGroup().getId(),
                e.getPaidBy().getId(), e.getPaidBy().getName(),
                e.getDescription(), e.getTotalAmountPaise(),
                e.getSplitType(), splitDtos, e.getCreatedAt()
        );
    }
}
