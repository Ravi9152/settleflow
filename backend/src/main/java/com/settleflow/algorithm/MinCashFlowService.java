package com.settleflow.algorithm;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Graph-Based Min-Cash-Flow Debt Simplification Algorithm.
 *
 * <p>Algorithm:
 * <ol>
 *   <li>Aggregate pairwise debts into a single net balance per user (zero-sum invariant: sum(net) == 0).</li>
 *   <li>Partition non-zero users into two max-heaps:
 *       <ul>
 *         <li>creditorsHeap: users owed money (net &gt; 0), ordered by largest credit first</li>
 *         <li>debtorsHeap:   users who owe money (net &lt; 0), ordered by largest debt magnitude first</li>
 *       </ul>
 *   </li>
 *   <li>Greedily match top creditor with top debtor, settle min(credit, debt), and re-insert
 *       whichever user still has a remaining non-zero balance.</li>
 * </ol>
 *
 * <p>Complexity:
 * <ul>
 *   <li>Time:  O(E + N log N), where E = raw expense split edges and N = group members.</li>
 *   <li>Space: O(N) for heaps and balance map.</li>
 *   <li>Output: At most (N - 1) directed settlement transactions.</li>
 * </ul>
 *
 * <p>Interview Note: Finding the absolute global minimum number of transactions across all
 * possible subset-sum cancellations is NP-Complete. The greedy two-heap heuristic runs in
 * O(N log N) and produces optimal or near-optimal reductions in real-world fintech groups.
 */
@Service
public class MinCashFlowService {

    public record DebtEdge(UUID fromUserId, UUID toUserId, long amountPaise) {}

    public record SimplificationResult(
            List<DebtEdge> rawEdges,
            List<DebtEdge> simplifiedEdges,
            int rawTransactionCount,
            int simplifiedTransactionCount,
            int transactionsSaved,
            double reductionPercent
    ) {}

    private static final class BalanceNode {
        final UUID userId;
        long amountPaise; // always positive magnitude

        BalanceNode(UUID userId, long amountPaise) {
            this.userId = userId;
            this.amountPaise = amountPaise;
        }
    }

    /**
     * Simplifies a set of raw directed debt edges into minimal cash-flow transfers.
     */
    public SimplificationResult simplify(List<DebtEdge> rawDirectedEdges) {
        Map<UUID, Long> netBalances = new HashMap<>();
        Map<String, Long> pairwise = new LinkedHashMap<>();

        for (DebtEdge edge : rawDirectedEdges) {
            if (edge.amountPaise() <= 0 || edge.fromUserId().equals(edge.toUserId())) {
                continue;
            }
            netBalances.merge(edge.fromUserId(), -edge.amountPaise(), Long::sum);
            netBalances.merge(edge.toUserId(), edge.amountPaise(), Long::sum);

            // Aggregate raw pairwise edge (from -> to) for fair before/after graph comparison
            String a = edge.fromUserId().toString();
            String b = edge.toUserId().toString();
            if (a.compareTo(b) < 0) {
                pairwise.merge(a + "|" + b, edge.amountPaise(), Long::sum);
            } else {
                pairwise.merge(b + "|" + a, -edge.amountPaise(), Long::sum);
            }
        }

        List<DebtEdge> aggregatedRawEdges = new ArrayList<>();
        for (Map.Entry<String, Long> entry : pairwise.entrySet()) {
            long val = entry.getValue();
            if (val == 0) continue;
            String[] parts = entry.getKey().split("\\|");
            UUID u1 = UUID.fromString(parts[0]);
            UUID u2 = UUID.fromString(parts[1]);
            if (val > 0) {
                aggregatedRawEdges.add(new DebtEdge(u1, u2, val));
            } else {
                aggregatedRawEdges.add(new DebtEdge(u2, u1, -val));
            }
        }

        List<DebtEdge> simplified = simplifyFromNetBalances(netBalances);

        int rawCount = aggregatedRawEdges.size();
        int simpCount = simplified.size();
        int saved = Math.max(0, rawCount - simpCount);
        double pct = rawCount == 0 ? 0.0 : Math.round(((double) saved / rawCount) * 1000.0) / 10.0;

        return new SimplificationResult(
                aggregatedRawEdges,
                simplified,
                rawCount,
                simpCount,
                saved,
                pct
        );
    }

    /**
     * Simplifies directly from a map of userId -> netBalancePaise.
     * Enforces zero-sum invariant before executing the greedy max-heap matching.
     */
    public List<DebtEdge> simplifyFromNetBalances(Map<UUID, Long> netBalances) {
        long netSum = 0L;
        Comparator<BalanceNode> maxHeapComparator = (a, b) -> {
            int cmp = Long.compare(b.amountPaise, a.amountPaise);
            return cmp != 0 ? cmp : a.userId.compareTo(b.userId);
        };

        PriorityQueue<BalanceNode> creditors = new PriorityQueue<>(maxHeapComparator);
        PriorityQueue<BalanceNode> debtors = new PriorityQueue<>(maxHeapComparator);

        for (Map.Entry<UUID, Long> entry : netBalances.entrySet()) {
            long balance = entry.getValue();
            netSum += balance;
            if (balance > 0) {
                creditors.offer(new BalanceNode(entry.getKey(), balance));
            } else if (balance < 0) {
                debtors.offer(new BalanceNode(entry.getKey(), -balance));
            }
        }

        if (netSum != 0L) {
            throw new IllegalStateException("Zero-sum invariant violated: sum of net balances is " + netSum);
        }

        List<DebtEdge> transfers = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            BalanceNode creditor = creditors.poll();
            BalanceNode debtor = debtors.poll();

            long settled = Math.min(creditor.amountPaise, debtor.amountPaise);
            transfers.add(new DebtEdge(debtor.userId, creditor.userId, settled));

            creditor.amountPaise -= settled;
            debtor.amountPaise -= settled;

            if (creditor.amountPaise > 0) {
                creditors.offer(creditor);
            }
            if (debtor.amountPaise > 0) {
                debtors.offer(debtor);
            }
        }
        return transfers;
    }
}
