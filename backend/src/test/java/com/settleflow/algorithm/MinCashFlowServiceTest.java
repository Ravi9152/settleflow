package com.settleflow.algorithm;

import com.settleflow.algorithm.MinCashFlowService.DebtEdge;
import com.settleflow.algorithm.MinCashFlowService.SimplificationResult;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.*;

class MinCashFlowServiceTest {

    private final MinCashFlowService service = new MinCashFlowService();

    @Test
    void circularDebtCancelsCompletelyToZeroTransactions() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        // A -> B (500), B -> C (500), C -> A (500) => everyone net 0!
        SimplificationResult result = service.simplify(List.of(
                new DebtEdge(a, b, 50_000L),
                new DebtEdge(b, c, 50_000L),
                new DebtEdge(c, a, 50_000L)
        ));

        assertThat(result.rawTransactionCount()).isEqualTo(3);
        assertThat(result.simplifiedTransactionCount()).isZero();
        assertThat(result.transactionsSaved()).isEqualTo(3);
        assertThat(result.reductionPercent()).isEqualTo(100.0);
    }

    @Test
    void complexGraphPreservesEveryUsersNetBalanceAndAtMostNMinusOneEdges() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();

        // Dense 7-edge graph across 5 users -> simplified <= 4 edges
        List<DebtEdge> raw = List.of(
                new DebtEdge(a, b, 10_000L),
                new DebtEdge(a, c, 15_000L),
                new DebtEdge(b, c, 8_000L),
                new DebtEdge(b, d, 12_000L),
                new DebtEdge(c, d, 5_000L),
                new DebtEdge(d, e, 20_000L),
                new DebtEdge(e, a, 7_000L)
        );

        SimplificationResult result = service.simplify(raw);

        assertThat(result.simplifiedTransactionCount()).isLessThanOrEqualTo(4);
        assertThat(result.transactionsSaved()).isGreaterThan(0);

        // Verify exact net balance conservation before vs after
        Map<UUID, Long> netBefore = computeNet(raw);
        Map<UUID, Long> netAfter = computeNet(result.simplifiedEdges());
        assertThat(netAfter).isEqualTo(netBefore);
    }

    @Test
    void zeroSumInvariantViolationThrows() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        assertThatThrownBy(() -> service.simplifyFromNetBalances(Map.of(a, 500L, b, -400L)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Zero-sum invariant");
    }

    @Test
    void emptyGraphReturnsEmptyResult() {
        SimplificationResult result = service.simplify(List.of());
        assertThat(result.rawTransactionCount()).isZero();
        assertThat(result.simplifiedTransactionCount()).isZero();
        assertThat(result.reductionPercent()).isZero();
    }

    private Map<UUID, Long> computeNet(List<DebtEdge> edges) {
        Map<UUID, Long> net = new HashMap<>();
        for (DebtEdge e : edges) {
            net.merge(e.fromUserId(), -e.amountPaise(), Long::sum);
            net.merge(e.toUserId(), e.amountPaise(), Long::sum);
        }
        net.values().removeIf(v -> v == 0L);
        return net;
    }
}
