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
 * Splits totalAmountPaise equally with deterministic paise-remainder distribution.
 * Example: 10000 paise (₹100.00) among 3 users -> 3334, 3333, 3333 (exact sum = 10000).
 */
@Component
public class EqualSplitStrategy implements SplitStrategy {
    @Override
    public SplitType getSplitType() {
        return SplitType.EQUAL;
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
        for (SplitParticipantInput p : participants) {
            if (!seen.add(p.userId())) {
                throw ApiException.badRequest("DUPLICATE_PARTICIPANT", "Duplicate participant in split: " + p.userId());
            }
        }

        int count = participants.size();
        long baseShare = totalAmountPaise / count;
        long remainder = totalAmountPaise % count;

        List<ComputedSplit> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long share = baseShare + (i < remainder ? 1L : 0L);
            result.add(new ComputedSplit(participants.get(i).userId(), share, null));
        }
        return result;
    }
}
