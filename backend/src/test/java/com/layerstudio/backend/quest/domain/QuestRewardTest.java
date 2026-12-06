package com.layerstudio.backend.quest.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QuestRewardTest {

    @ParameterizedTest(name = "보상 {0}을 {1}만큼 감액하면 {2}")
    @CsvSource({
            "100, 0.0, 100",
            "100, 0.1, 90",
            "15, 0.1, 14",   // 13.5는 올림
            "13, 0.1, 12",   // 11.7은 반올림
            "100, 1.0, 0",
            "100, 1.5, 0",   // 감액이 100%를 넘어도 음수가 되지 않는다
    })
    void reducesEachAmountWithRoundingAndNeverBelowZero(int original, double rate, int expected) {
        QuestReward reduced = new QuestReward(original, original).reducedBy(rate);

        assertThat(reduced).isEqualTo(new QuestReward(expected, expected));
    }

    @Test
    void reducesExpAndPointIndependently() {
        assertThat(new QuestReward(30, 15).reducedBy(0.1D)).isEqualTo(new QuestReward(27, 14));
    }

    @Test
    void rejectsNegativeAmounts() {
        assertThatThrownBy(() -> new QuestReward(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QuestReward(0, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
