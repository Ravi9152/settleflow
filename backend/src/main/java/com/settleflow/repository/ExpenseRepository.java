package com.settleflow.repository;

import com.settleflow.domain.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    @Query("SELECT DISTINCT e FROM Expense e JOIN FETCH e.paidBy LEFT JOIN FETCH e.splits s LEFT JOIN FETCH s.user WHERE e.group.id = :groupId ORDER BY e.createdAt DESC")
    List<Expense> findAllByGroupIdWithDetails(@Param("groupId") UUID groupId);

    @Query("SELECT DISTINCT e FROM Expense e JOIN FETCH e.paidBy LEFT JOIN FETCH e.splits s LEFT JOIN FETCH s.user WHERE e.group.id IN :groupIds ORDER BY e.createdAt DESC")
    List<Expense> findAllByGroupIdsWithDetails(@Param("groupIds") List<UUID> groupIds);
}
