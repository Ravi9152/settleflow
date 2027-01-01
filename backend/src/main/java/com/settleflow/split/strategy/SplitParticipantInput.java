package com.settleflow.split.strategy;

import java.math.BigDecimal;
import java.util.UUID;

public record SplitParticipantInput(
        UUID userId,
        Long exactAmountPaise,
        BigDecimal percentage
) {}
