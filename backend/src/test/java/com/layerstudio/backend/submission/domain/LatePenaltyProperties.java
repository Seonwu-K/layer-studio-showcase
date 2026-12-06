package com.layerstudio.backend.submission.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.layerstudio.backend.quest.domain.QuestReward;
import java.time.LocalDateTime;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * 지각 감액이 어떤 마감·제출 시각·보상 조합에서도 지켜야 하는 속성. 불변식 REWARD-001, REWARD-002.
 */
class LatePenaltyProperties {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0);
    private static final long MINUTES_IN_YEAR = 365L * 24 * 60;
    private static final long MAX_DELAY_MINUTES = 60L * 24 * 60;

    @Property
    void reducedRewardIsNeverNegativeAndNeverExceedsTheOriginal(
            @ForAll @LongRange(min = 0, max = MINUTES_IN_YEAR) long dueOffsetMinutes,
            @ForAll @LongRange(min = -MAX_DELAY_MINUTES, max = MAX_DELAY_MINUTES) long delayMinutes,
            @ForAll @IntRange(min = 0, max = 1_000_000) int exp,
            @ForAll @IntRange(min = 0, max = 1_000_000) int point
    ) {
        LocalDateTime dueAt = BASE.plusMinutes(dueOffsetMinutes);
        QuestReward reduced = LatePenalty.of(dueAt, dueAt.plusMinutes(delayMinutes)).applyTo(new QuestReward(exp, point));

        assertThat(reduced.exp()).isBetween(0, exp);
        assertThat(reduced.point()).isBetween(0, point);
    }

    @Property
    void submittingByTheDueTimeKeepsTheFullReward(
            @ForAll @LongRange(min = 0, max = MINUTES_IN_YEAR) long dueOffsetMinutes,
            @ForAll @LongRange(min = 0, max = MAX_DELAY_MINUTES) long earlyMinutes,
            @ForAll @IntRange(min = 0, max = 1_000_000) int amount
    ) {
        LocalDateTime dueAt = BASE.plusMinutes(dueOffsetMinutes);
        LatePenalty penalty = LatePenalty.of(dueAt, dueAt.minusMinutes(earlyMinutes));

        assertThat(penalty.isLate()).isFalse();
        assertThat(penalty.applyTo(new QuestReward(amount, amount))).isEqualTo(new QuestReward(amount, amount));
    }

    @Property
    void anyLatenessIsMarkedLateAndCostsAtLeastTenPercent(
            @ForAll @LongRange(min = 0, max = MINUTES_IN_YEAR) long dueOffsetMinutes,
            @ForAll @LongRange(min = 1, max = MAX_DELAY_MINUTES) long lateMinutes
    ) {
        LocalDateTime dueAt = BASE.plusMinutes(dueOffsetMinutes);
        LatePenalty penalty = LatePenalty.of(dueAt, dueAt.plusMinutes(lateMinutes));

        assertThat(penalty.isLate()).isTrue();
        assertThat(penalty.applyTo(new QuestReward(100, 100)).point()).isLessThanOrEqualTo(90);
    }

    @Property
    void submittingLaterNeverPaysMore(
            @ForAll @LongRange(min = 0, max = MINUTES_IN_YEAR) long dueOffsetMinutes,
            @ForAll @LongRange(min = -MAX_DELAY_MINUTES, max = MAX_DELAY_MINUTES) long firstDelay,
            @ForAll @LongRange(min = 0, max = MAX_DELAY_MINUTES) long extraDelay,
            @ForAll @IntRange(min = 0, max = 1_000_000) int amount
    ) {
        LocalDateTime dueAt = BASE.plusMinutes(dueOffsetMinutes);
        QuestReward reward = new QuestReward(amount, amount);
        QuestReward earlier = LatePenalty.of(dueAt, dueAt.plusMinutes(firstDelay)).applyTo(reward);
        QuestReward later = LatePenalty.of(dueAt, dueAt.plusMinutes(firstDelay + extraDelay)).applyTo(reward);

        assertThat(later.point()).isLessThanOrEqualTo(earlier.point());
        assertThat(later.exp()).isLessThanOrEqualTo(earlier.exp());
    }
}
