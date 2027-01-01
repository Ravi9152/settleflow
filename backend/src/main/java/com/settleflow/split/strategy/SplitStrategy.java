package com.settleflow.split.strategy;

import com.settleflow.domain.SplitType;
import java.util.List;

/**
 * Strategy Pattern interface for computing participant expense shares.
 * Adding a new split rule (e.g., SHARES or WEIGHTED) only requires implementing this interface
 * and registering it as a Spring bean (Open/Closed Principle).
 */
public interface SplitStrategy {
    SplitType getSplitType();

    List<ComputedSplit> calculateSplits(long totalAmountPaise, List<SplitParticipantInput> participants);
}
