package com.settleflow.repository;

import com.settleflow.domain.WalletAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WalletAccountRepository extends JpaRepository<WalletAccount, UUID> {
    Optional<WalletAccount> findByUserId(UUID userId);

    /**
     * Pessimistic write lock (SELECT ... FOR UPDATE).
     * Always acquire multiple wallet locks in sorted UUID order to eliminate AB-BA deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WalletAccount w JOIN FETCH w.user WHERE w.id = :id")
    Optional<WalletAccount> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WalletAccount w JOIN FETCH w.user WHERE w.user.id = :userId")
    Optional<WalletAccount> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Query("SELECT w FROM WalletAccount w JOIN FETCH w.user WHERE w.user.id IN :userIds ORDER BY w.id ASC")
    List<WalletAccount> findAllByUserIds(@Param("userIds") List<UUID> userIds);

    @Query("SELECT COALESCE(SUM(w.balancePaise), 0) FROM WalletAccount w")
    long sumAllBalances();

    boolean existsByBalancePaiseLessThan(long amountPaise);
}
