package com.layerstudio.backend.submission.domain;

import com.layerstudio.backend.userquest.domain.UserQuestStatus;

/**
 * 검수 결과로 지정할 수 있는 값. {@link SubmissionStatus}를 그대로 받으면 검수 대상 상태인
 * {@code PENDING}까지 요청으로 들어올 수 있다. 그 경우 제출물은 계속 {@code PENDING}으로
 * 남는데 과제 상태만 {@code REJECTED}로 바뀌어 둘이 어긋나고, 같은 제출물을 반복 검수할 수도
 * 있다. 계약 자체를 최종 상태 셋으로 좁혀서 그 입력이 아예 들어올 수 없게 한다.
 *
 * <p>결정 하나가 제출물과 과제의 상태를 함께 정하므로, 두 상태의 짝을 여기 한 곳에 둔다.
 */
public enum ReviewDecision {
    APPROVED(SubmissionStatus.APPROVED, UserQuestStatus.APPROVED),
    REWORK_REQUESTED(SubmissionStatus.REWORK_REQUESTED, UserQuestStatus.REWORK_REQUESTED),
    REJECTED(SubmissionStatus.REJECTED, UserQuestStatus.REJECTED);

    private final SubmissionStatus submissionStatus;
    private final UserQuestStatus userQuestStatus;

    ReviewDecision(SubmissionStatus submissionStatus, UserQuestStatus userQuestStatus) {
        this.submissionStatus = submissionStatus;
        this.userQuestStatus = userQuestStatus;
    }

    public SubmissionStatus toSubmissionStatus() {
        return submissionStatus;
    }

    public UserQuestStatus toUserQuestStatus() {
        return userQuestStatus;
    }
}
