package com.settleflow.repository;

import com.settleflow.domain.LedgerEntry;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    @Query("SELECT l FROM LedgerEntry l JOIN FETCH l.transaction WHERE l.wallet.id = :walletId ORDER BY l.createdAt DESC")
    List<LedgerEntry> findRecentByWalletId(@Param("walletId") UUID walletId, Pageable pageable);
}
