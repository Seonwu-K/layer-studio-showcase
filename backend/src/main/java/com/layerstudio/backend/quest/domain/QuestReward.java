package com.layerstudio.backend.quest.domain;

/**
 * 과제 하나로 지급되는 보상(EXP, 포인트). 두 값은 항상 함께 지급·회수되므로 한 값으로 다룬다.
 */
public record QuestReward(int exp, int point) {

    public static final QuestReward NONE = new QuestReward(0, 0);

    public QuestReward {
        if (exp < 0 || point < 0) {
            throw new IllegalArgumentException("reward must not be negative: exp=" + exp + ", point=" + point);
        }
    }

    /**
     * 감액 비율만큼 줄인 보상. 비율이 1 이상이면 0이 되고, 소수점은 반올림한다.
     */
    public QuestReward reducedBy(double rate) {
        double ratio = Math.max(0D, 1D - rate);
        return new QuestReward(
                (int) Math.round(exp * ratio),
                (int) Math.round(point * ratio)
        );
    }
}
