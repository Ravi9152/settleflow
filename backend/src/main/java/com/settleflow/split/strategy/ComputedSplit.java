package com.settleflow.split.strategy;

import java.math.BigDecimal;
import java.util.UUID;

public record ComputedSplit(
        UUID userId,
        long owedAmountPaise,
        BigDecimal percentage
) {}
