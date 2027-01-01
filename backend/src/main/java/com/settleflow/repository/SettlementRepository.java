package com.settleflow.repository;

import com.settleflow.domain.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface SettlementRepository extends JpaRepository<Settlement, UUID> {
    @Query("SELECT s FROM Settlement s JOIN FETCH s.fromUser JOIN FETCH s.toUser WHERE s.group.id = :groupId ORDER BY s.createdAt DESC")
    List<Settlement> findAllByGroupIdWithUsers(@Param("groupId") UUID groupId);
}
