package com.settleflow.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "expenses")
public class Expense {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private ExpenseGroup group;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paid_by_user_id", nullable = false)
    private User paidBy;

    @Column(nullable = false, length = 200)
    private String description;

    @Column(name = "total_amount_paise", nullable = false)
    private long totalAmountPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 16)
    private SplitType splitType;

    @OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ExpenseSplit> splits = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Expense() {}

    public Expense(UUID id, ExpenseGroup group, User paidBy, String description, long totalAmountPaise, SplitType splitType) {
        this.id = id;
        this.group = group;
        this.paidBy = paidBy;
        this.description = description;
        this.totalAmountPaise = totalAmountPaise;
        this.splitType = splitType;
        this.createdAt = Instant.now();
    }

    public void addSplit(ExpenseSplit split) {
        this.splits.add(split);
    }

    public UUID getId() { return id; }
    public ExpenseGroup getGroup() { return group; }
    public User getPaidBy() { return paidBy; }
    public String getDescription() { return description; }
    public long getTotalAmountPaise() { return totalAmountPaise; }
    public SplitType getSplitType() { return splitType; }
    public List<ExpenseSplit> getSplits() { return splits; }
    public Instant getCreatedAt() { return createdAt; }
}
