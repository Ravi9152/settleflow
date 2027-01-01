package com.settleflow.service;

import com.settleflow.domain.TransactionType;
import com.settleflow.domain.User;
import com.settleflow.domain.WalletAccount;
import com.settleflow.dto.ApiDtos.WalletTransactionResponse;
import com.settleflow.exception.ApiException;
import com.settleflow.repository.UserRepository;
import com.settleflow.repository.WalletAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class WalletConcurrencyIntegrationTest {

    @Autowired
    private WalletService walletService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletAccountRepository walletRepository;

    @MockBean
    private StringRedisTemplate redisTemplate;

    private User alice;
    private User bob;

    @BeforeEach
    void setup() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = userRepository.save(new User(UUID.randomUUID(), "Alice", "alice-" + suffix + "@test.dev", "hash", "AL"));
        bob = userRepository.save(new User(UUID.randomUUID(), "Bob", "bob-" + suffix + "@test.dev", "hash", "BO"));
        walletRepository.save(new WalletAccount(UUID.randomUUID(), alice, 100_000L)); // ₹1,000.00
        walletRepository.save(new WalletAccount(UUID.randomUUID(), bob, 100_000L));   // ₹1,000.00
    }

    @Test
    void idempotencyKeyPreventsDoubleDebitAndFlagsReplay() {
        String key = "idem-" + UUID.randomUUID();

        WalletTransactionResponse first = walletService.transfer(
                alice.getId(), bob.getId(), 25_000L, "Coffee split", key, TransactionType.TRANSFER);
        WalletTransactionResponse second = walletService.transfer(
                alice.getId(), bob.getId(), 25_000L, "Coffee split", key, TransactionType.TRANSFER);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.transactionId()).isEqualTo(first.transactionId());

        assertThat(walletService.getWalletByUserId(alice.getId()).balancePaise()).isEqualTo(75_000L);
        assertThat(walletService.getWalletByUserId(bob.getId()).balancePaise()).isEqualTo(125_000L);
    }

    @Test
    void idempotencyKeyWithMutatedPayloadReturns422() {
        String key = "idem-mismatch-" + UUID.randomUUID();

        walletService.transfer(alice.getId(), bob.getId(), 10_000L, "Dinner", key, TransactionType.TRANSFER);

        assertThatThrownBy(() -> walletService.transfer(
                alice.getId(), bob.getId(), 99_999L, "Dinner", key, TransactionType.TRANSFER))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "IDEMPOTENCY_KEY_PAYLOAD_MISMATCH")
                .hasFieldOrPropertyWithValue("status", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void twentyConcurrentRequestsWithSameIdempotencyKeyDebitExactlyOnce() throws Exception {
        int threads = 20;
        String sharedKey = "idem-storm-" + UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<WalletTransactionResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return walletService.transfer(
                        alice.getId(), bob.getId(), 15_000L, "Double-click storm", sharedKey, TransactionType.TRANSFER);
            }));
        }

        ready.await();
        start.countDown();

        UUID canonicalTxId = null;
        int freshCount = 0;
        for (Future<WalletTransactionResponse> f : futures) {
            WalletTransactionResponse res = f.get(15, TimeUnit.SECONDS);
            if (canonicalTxId == null) {
                canonicalTxId = res.transactionId();
            } else {
                assertThat(res.transactionId()).isEqualTo(canonicalTxId);
            }
            if (!res.replayed()) freshCount++;
        }
        pool.shutdown();

        assertThat(freshCount).isEqualTo(1);
        assertThat(walletService.getWalletByUserId(alice.getId()).balancePaise()).isEqualTo(85_000L);
        assertThat(walletService.getWalletByUserId(bob.getId()).balancePaise()).isEqualTo(115_000L);
    }

    @Test
    void opposingConcurrentTransfersNeverDeadlockAndConserveTotalMoney() throws Exception {
        int pairs = 25; // 50 concurrent transfers (25 A->B and 25 B->A)
        int totalThreads = pairs * 2;
        long initialTotal = walletService.getWalletByUserId(alice.getId()).balancePaise()
                + walletService.getWalletByUserId(bob.getId()).balancePaise();

        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < pairs; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                start.await();
                walletService.transfer(alice.getId(), bob.getId(), 1_000L,
                        "A->B #" + idx, "ab-" + UUID.randomUUID(), TransactionType.TRANSFER);
                return true;
            }));
            futures.add(pool.submit(() -> {
                start.await();
                walletService.transfer(bob.getId(), alice.getId(), 1_000L,
                        "B->A #" + idx, "ba-" + UUID.randomUUID(), TransactionType.TRANSFER);
                return true;
            }));
        }

        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> f : futures) {
            if (f.get(30, TimeUnit.SECONDS)) succeeded++;
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(totalThreads);
        long aliceFinal = walletService.getWalletByUserId(alice.getId()).balancePaise();
        long bobFinal = walletService.getWalletByUserId(bob.getId()).balancePaise();
        assertThat(aliceFinal + bobFinal).isEqualTo(initialTotal);
        assertThat(aliceFinal).isEqualTo(100_000L);
        assertThat(bobFinal).isEqualTo(100_000L);
    }

    @Test
    void concurrentTransfersRespectBalanceConstraintWithoutOverdraft() throws Exception {
        // Alice has ₹1,000.00; 10 concurrent ₹400.00 transfers -> exactly 2 succeed, 8 fail, final = ₹200.00
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger insufficientCount = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    walletService.transfer(alice.getId(), bob.getId(), 40_000L,
                            "Race overdraft test", "ov-" + UUID.randomUUID(), TransactionType.TRANSFER);
                    successCount.incrementAndGet();
                } catch (ApiException ex) {
                    if ("INSUFFICIENT_BALANCE".equals(ex.getCode())) {
                        insufficientCount.incrementAndGet();
                    } else {
                        throw ex;
                    }
                }
                return null;
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(successCount.get()).isEqualTo(2);
        assertThat(insufficientCount.get()).isEqualTo(8);
        assertThat(walletService.getWalletByUserId(alice.getId()).balancePaise()).isEqualTo(20_000L);
        assertThat(walletService.getWalletByUserId(bob.getId()).balancePaise()).isEqualTo(180_000L);
    }
}
