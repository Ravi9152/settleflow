package com.settleflow.repository;

import com.settleflow.domain.ExpenseGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, UUID> {
    @Query("SELECT DISTINCT g FROM ExpenseGroup g JOIN FETCH g.members m WHERE EXISTS (SELECT 1 FROM ExpenseGroup g2 JOIN g2.members m2 WHERE g2.id = g.id AND m2.id = :userId) ORDER BY g.createdAt DESC")
    List<ExpenseGroup> findAllByMemberId(@Param("userId") UUID userId);

    @Query("SELECT g FROM ExpenseGroup g JOIN FETCH g.members JOIN FETCH g.createdBy WHERE g.id = :groupId")
    Optional<ExpenseGroup> findByIdWithMembers(@Param("groupId") UUID groupId);
}
