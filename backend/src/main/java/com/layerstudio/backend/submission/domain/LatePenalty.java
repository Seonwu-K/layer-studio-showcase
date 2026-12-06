package com.layerstudio.backend.submission.domain;

import com.layerstudio.backend.quest.domain.QuestReward;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 제출 시점에 확정되는 지각 감액. 마감을 넘긴 날짜 수(당일 포함)마다 보상의 10%를 깎는다.
 * 제출 시각으로 한 번 계산해 저장하므로, 검수가 늦어져도 감액은 달라지지 않는다.
 */
@Embeddable
public class LatePenalty {

    private static final double RATE_PER_DAY = 0.1D;

    @Column(name = "is_late", nullable = false)
    private boolean late;

    @Column(name = "penalty_rate")
    private double rate;

    protected LatePenalty() {
    }

    private LatePenalty(boolean late, double rate) {
        this.late = late;
        this.rate = rate;
    }

    public static LatePenalty of(LocalDateTime dueAt, LocalDateTime submittedAt) {
        if (!submittedAt.isAfter(dueAt)) {
            return new LatePenalty(false, 0D);
        }

        long daysLate = ChronoUnit.DAYS.between(dueAt.toLocalDate(), submittedAt.toLocalDate()) + 1;
        return new LatePenalty(true, daysLate * RATE_PER_DAY);
    }

    public QuestReward applyTo(QuestReward reward) {
        return reward.reducedBy(rate);
    }

    public boolean isLate() {
        return late;
    }

    public double getRate() {
        return rate;
    }
}
