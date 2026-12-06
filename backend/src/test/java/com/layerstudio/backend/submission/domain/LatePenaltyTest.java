package com.layerstudio.backend.submission.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.layerstudio.backend.quest.domain.QuestReward;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class LatePenaltyTest {

    private static final LocalDateTime DUE_AT = LocalDateTime.of(2026, 9, 10, 18, 0);
    private static final QuestReward REWARD = new QuestReward(100, 50);

    @Test
    void submittingExactlyAtDueAtIsNotLate() {
        LatePenalty penalty = LatePenalty.of(DUE_AT, DUE_AT);

        assertThat(penalty.isLate()).isFalse();
        assertThat(penalty.getRate()).isZero();
        assertThat(penalty.applyTo(REWARD)).isEqualTo(REWARD);
    }

    @Test
    void submittingBeforeDueAtIsNotLate() {
        LatePenalty penalty = LatePenalty.of(DUE_AT, DUE_AT.minusNanos(1));

        assertThat(penalty.isLate()).isFalse();
        assertThat(penalty.applyTo(REWARD)).isEqualTo(REWARD);
    }

    @Test
    void anyDelayOnTheDueDateCostsTenPercent() {
        LatePenalty penalty = LatePenalty.of(DUE_AT, DUE_AT.plusNanos(1));

        assertThat(penalty.isLate()).isTrue();
        assertThat(penalty.getRate()).isCloseTo(0.1D, within(1e-9));
        assertThat(penalty.applyTo(REWARD)).isEqualTo(new QuestReward(90, 45));
    }

    @Test
    void penaltyCountsCalendarDaysNotElapsedHours() {
        // 마감 23:59, 제출 다음 날 00:01. 2분 늦었지만 날짜가 바뀌어 이틀치(20%)가 깎인다.
        LocalDateTime dueAt = LocalDateTime.of(2026, 9, 10, 23, 59);
        LatePenalty penalty = LatePenalty.of(dueAt, dueAt.plusMinutes(2));

        assertThat(penalty.getRate()).isCloseTo(0.2D, within(1e-9));
        assertThat(penalty.applyTo(REWARD)).isEqualTo(new QuestReward(80, 40));
    }

    @Test
    void sameDayCountIsSharedByAnyTimeOfThatDay() {
        LatePenalty early = LatePenalty.of(DUE_AT, LocalDateTime.of(2026, 9, 12, 0, 0));
        LatePenalty late = LatePenalty.of(DUE_AT, LocalDateTime.of(2026, 9, 12, 23, 59, 59));

        assertThat(early.getRate()).isCloseTo(0.3D, within(1e-9));
        assertThat(late.getRate()).isCloseTo(early.getRate(), within(1e-9));
    }

    @Test
    void rewardReachesZeroOnTheTenthLateDayAndStaysThere() {
        LatePenalty ninthDay = LatePenalty.of(DUE_AT, DUE_AT.plusDays(8));
        LatePenalty tenthDay = LatePenalty.of(DUE_AT, DUE_AT.plusDays(9));
        LatePenalty muchLater = LatePenalty.of(DUE_AT, DUE_AT.plusDays(30));

        assertThat(ninthDay.applyTo(REWARD)).isEqualTo(new QuestReward(10, 5));
        assertThat(tenthDay.applyTo(REWARD)).isEqualTo(QuestReward.NONE);
        assertThat(muchLater.applyTo(REWARD)).isEqualTo(QuestReward.NONE);
    }
}
