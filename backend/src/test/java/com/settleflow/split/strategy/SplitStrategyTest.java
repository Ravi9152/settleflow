package com.settleflow.split.strategy;

import com.settleflow.domain.SplitType;
import com.settleflow.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class SplitStrategyTest {

    private final EqualSplitStrategy equal = new EqualSplitStrategy();
    private final ExactSplitStrategy exact = new ExactSplitStrategy();
    private final PercentageSplitStrategy percentage = new PercentageSplitStrategy();
    private final SplitStrategyFactory factory = new SplitStrategyFactory(List.of(equal, exact, percentage));

    @Test
    void equalSplitDistributesRemainderDeterministically() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();

        // ₹100.00 (10000 paise) split 3 ways -> 3334 + 3333 + 3333 = 10000 (zero penny loss)
        List<ComputedSplit> splits = factory.getStrategy(SplitType.EQUAL).calculateSplits(
                10_000L,
                List.of(
                        new SplitParticipantInput(u1, null, null),
                        new SplitParticipantInput(u2, null, null),
                        new SplitParticipantInput(u3, null, null)
                )
        );

        assertThat(splits).hasSize(3);
        assertThat(splits.stream().mapToLong(ComputedSplit::owedAmountPaise).toArray())
                .containsExactly(3334L, 3333L, 3333L);
        assertThat(splits.stream().mapToLong(ComputedSplit::owedAmountPaise).sum()).isEqualTo(10_000L);
    }

    @Test
    void exactSplitValidatesStrictSumEquality() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();

        List<ComputedSplit> valid = factory.getStrategy(SplitType.EXACT).calculateSplits(
                5000L,
                List.of(
                        new SplitParticipantInput(u1, 3200L, null),
                        new SplitParticipantInput(u2, 1800L, null)
                )
        );
        assertThat(valid.stream().mapToLong(ComputedSplit::owedAmountPaise).sum()).isEqualTo(5000L);

        assertThatThrownBy(() -> exact.calculateSplits(
                5000L,
                List.of(
                        new SplitParticipantInput(u1, 3000L, null),
                        new SplitParticipantInput(u2, 1800L, null)
                )
        ))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "EXACT_SUM_MISMATCH")
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void percentageSplitHandlesRepeatingDecimalsWithoutPennyLoss() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();

        List<ComputedSplit> splits = factory.getStrategy(SplitType.PERCENTAGE).calculateSplits(
                10_000L,
                List.of(
                        new SplitParticipantInput(u1, null, new BigDecimal("33.33")),
                        new SplitParticipantInput(u2, null, new BigDecimal("33.33")),
                        new SplitParticipantInput(u3, null, new BigDecimal("33.34"))
                )
        );

        assertThat(splits.stream().mapToLong(ComputedSplit::owedAmountPaise).sum()).isEqualTo(10_000L);
        assertThat(splits.get(0).owedAmountPaise()).isEqualTo(3333L);
        assertThat(splits.get(1).owedAmountPaise()).isEqualTo(3333L);
        assertThat(splits.get(2).owedAmountPaise()).isEqualTo(3334L);
    }

    @Test
    void percentageSplitRejectsSumNotEqualToHundred() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();

        assertThatThrownBy(() -> percentage.calculateSplits(
                10_000L,
                List.of(
                        new SplitParticipantInput(u1, null, new BigDecimal("40.00")),
                        new SplitParticipantInput(u2, null, new BigDecimal("50.00"))
                )
        ))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "PERCENTAGE_SUM_MISMATCH");
    }

    @Test
    void duplicateParticipantIsRejected() {
        UUID u1 = UUID.randomUUID();
        assertThatThrownBy(() -> equal.calculateSplits(
                1000L,
                List.of(
                        new SplitParticipantInput(u1, null, null),
                        new SplitParticipantInput(u1, null, null)
                )
        ))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "DUPLICATE_PARTICIPANT");
    }
}
