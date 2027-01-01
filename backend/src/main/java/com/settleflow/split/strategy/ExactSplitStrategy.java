package com.settleflow.split.strategy;

import com.settleflow.domain.SplitType;
import com.settleflow.exception.ApiException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Validates that every participant supplies an explicit non-negative exact amount
 * and that the sum strictly equals totalAmountPaise.
 */
@Component
public class ExactSplitStrategy implements SplitStrategy {
    @Override
    public SplitType getSplitType() {
        return SplitType.EXACT;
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
        long sum = 0L;
        List<ComputedSplit> result = new ArrayList<>(participants.size());

        for (SplitParticipantInput p : participants) {
            if (!seen.add(p.userId())) {
                throw ApiException.badRequest("DUPLICATE_PARTICIPANT", "Duplicate participant in split: " + p.userId());
            }
            if (p.exactAmountPaise() == null || p.exactAmountPaise() < 0) {
                throw ApiException.badRequest("INVALID_EXACT_SPLIT", "Each participant must have a non-negative exact amount");
            }
            sum = Math.addExact(sum, p.exactAmountPaise());
            result.add(new ComputedSplit(p.userId(), p.exactAmountPaise(), null));
        }

        if (sum != totalAmountPaise) {
            throw ApiException.badRequest(
                    "EXACT_SUM_MISMATCH",
                    String.format("Exact split sum (%d paise) must equal total amount (%d paise)", sum, totalAmountPaise)
            );
        }
        return result;
    }
}
