package com.settleflow.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "expense_splits")
public class ExpenseSplit {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "expense_id", nullable = false)
    private Expense expense;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "owed_amount_paise", nullable = false)
    private long owedAmountPaise;

    @Column(precision = 5, scale = 2)
    private BigDecimal percentage;

    protected ExpenseSplit() {}

    public ExpenseSplit(UUID id, Expense expense, User user, long owedAmountPaise, BigDecimal percentage) {
        this.id = id;
        this.expense = expense;
        this.user = user;
        this.owedAmountPaise = owedAmountPaise;
        this.percentage = percentage;
    }

    public UUID getId() { return id; }
    public Expense getExpense() { return expense; }
    public User getUser() { return user; }
    public long getOwedAmountPaise() { return owedAmountPaise; }
    public BigDecimal getPercentage() { return percentage; }
}
