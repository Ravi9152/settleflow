package com.settleflow.split.strategy;

import com.settleflow.domain.SplitType;
import com.settleflow.exception.ApiException;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Factory backed by Spring auto-injected Strategy beans (Open/Closed Principle).
 * Eliminates switch/if-else chains for split calculation.
 */
@Component
public class SplitStrategyFactory {
    private final Map<SplitType, SplitStrategy> strategies = new EnumMap<>(SplitType.class);

    public SplitStrategyFactory(List<SplitStrategy> strategyList) {
        for (SplitStrategy strategy : strategyList) {
            strategies.put(strategy.getSplitType(), strategy);
        }
    }

    public SplitStrategy getStrategy(SplitType splitType) {
        SplitStrategy strategy = strategies.get(splitType);
        if (strategy == null) {
            throw ApiException.badRequest("UNSUPPORTED_SPLIT_TYPE", "No strategy registered for split type: " + splitType);
        }
        return strategy;
    }
}
