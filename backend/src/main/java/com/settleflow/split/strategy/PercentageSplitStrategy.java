package com.settleflow.split.strategy;

import com.settleflow.domain.SplitType;
import com.settleflow.exception.ApiException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Computes splits using BigDecimal percentages summing to exactly 100.00.
 * Rounding remainders are distributed deterministically so the sum of owed paise
 * always equals totalAmountPaise (zero penny-loss invariant).
 */
@Component
public class PercentageSplitStrategy implements SplitStrategy {
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    @Override
    public SplitType getSplitType() {
        return SplitType.PERCENTAGE;
    }

    @Override
    public List<ComputedSplit> calculateSplits(long totalAmountPaise, List<SplitParticipantInput> participants) {
        if (totalAmountPaise <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Expense amount must be positive");
        }
        if (participants == null || participants.isEmpty()) {
            throw ApiException.badRequest("NO_PARTICIPANTS", "At least one participant is required");
        }

        Set<UUID> seen = new HashSet<>();
        BigDecimal totalPct = BigDecimal.ZERO;

        for (SplitParticipantInput p : participants) {
            if (!seen.add(p.userId())) {
                throw ApiException.badRequest("DUPLICATE_PARTICIPANT", "Duplicate participant in split: " + p.userId());
            }
            if (p.percentage() == null || p.percentage().compareTo(BigDecimal.ZERO) < 0) {
                throw ApiException.badRequest("INVALID_PERCENTAGE", "Each participant must have a non-negative percentage");
            }
            totalPct = totalPct.add(p.percentage());
        }

        if (totalPct.compareTo(ONE_HUNDRED) != 0) {
            throw ApiException.badRequest(
                    "PERCENTAGE_SUM_MISMATCH",
                    "Percentages must sum to exactly 100.00 (got " + totalPct.toPlainString() + ")"
            );
        }

        BigDecimal totalBd = BigDecimal.valueOf(totalAmountPaise);
        long[] shares = new long[participants.size()];
        long allocated = 0L;

        // First pass: floor each share to avoid over-allocation
        for (int i = 0; i < participants.size(); i++) {
            BigDecimal raw = totalBd.multiply(participants.get(i).percentage())
                    .divide(ONE_HUNDRED, 8, RoundingMode.DOWN);
            long floored = raw.setScale(0, RoundingMode.FLOOR).longValueExact();
            shares[i] = floored;
            allocated += floored;
        }

        // Second pass: distribute remaining paise deterministically
        long remainder = totalAmountPaise - allocated;
        for (int i = 0; i < participants.size() && remainder > 0; i++) {
            shares[i] += 1L;
            remainder--;
        }

        List<ComputedSplit> result = new ArrayList<>(participants.size());
        for (int i = 0; i < participants.size(); i++) {
            result.add(new ComputedSplit(
                    participants.get(i).userId(),
                    shares[i],
                    participants.get(i).percentage().setScale(2, RoundingMode.HALF_UP)
            ));
        }
        return result;
    }
}
