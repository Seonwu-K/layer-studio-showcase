package com.layerstudio.backend.submission.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.quest.domain.QuestDifficulty;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.quest.domain.QuestTemplate;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.userquest.domain.UserQuest;
import com.layerstudio.backend.userquest.domain.UserQuestStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

class SubmissionTest {

    private static final LocalDateTime ASSIGNED_AT = LocalDateTime.of(2026, 9, 1, 9, 0);
    private static final LocalDateTime DUE_AT = LocalDateTime.of(2026, 9, 10, 18, 0);
    private static final List<String> IMAGES = List.of("https://example.com/b.webp", "https://example.com/a.webp");

    private final User student = user(1L);
    private final User otherStudent = user(2L);
    private final UserQuest userQuest = UserQuest.assign(
            student,
            new QuestTemplate("과제", "설명", true, QuestDifficulty.EASY, "SKETCH", 100, 50, student),
            student, ASSIGNED_AT, DUE_AT, 1);

    private static User user(long id) {
        User user = new User(
                "student" + id + "@example.com", "encoded", "Student", "student" + id, null,
                UserRole.STUDENT, UserStatus.APPROVED, 100, 0, 0);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Submission submitAt(LocalDateTime submittedAt) {
        return Submission.submit(userQuest, student, "설명", IMAGES, 1, submittedAt);
    }

    @Test
    void submittingStartsPendingAndPutsTheQuestUnderReview() {
        Submission submission = submitAt(DUE_AT.minusDays(1));

        assertThat(submission.getStatus()).isEqualTo(SubmissionStatus.PENDING);
        assertThat(submission.isLate()).isFalse();
        assertThat(submission.getImageUrls()).containsExactlyElementsOf(IMAGES);
        assertThat(userQuest.getStatus()).isEqualTo(UserQuestStatus.UNDER_REVIEW);
        assertThat(userQuest.getLastSubmittedAt()).isEqualTo(DUE_AT.minusDays(1));
    }

    @Test
    void someoneElsesQuestCannotBeSubmitted() {
        assertThatThrownBy(() -> Submission.submit(userQuest, otherStudent, "설명", IMAGES, 1, DUE_AT))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThat(userQuest.getStatus()).isEqualTo(UserQuestStatus.ASSIGNED);
    }

    @Test
    void questUnderReviewCannotBeSubmittedAgain() {
        submitAt(DUE_AT.minusDays(1));

        assertThatThrownBy(() -> Submission.submit(userQuest, student, "설명", IMAGES, 2, DUE_AT))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.USER_QUEST_NOT_SUBMITTABLE));
    }

    @Test
    void onlyTheSubmitterPassesTheOwnershipCheck() {
        Submission submission = submitAt(DUE_AT);

        assertThatCode(() -> submission.requireSubmittedBy(1L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> submission.requireSubmittedBy(2L))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test
    void approvingOnTimeSubmissionGrantsTheFullReward() {
        Submission submission = submitAt(DUE_AT);
        LocalDateTime reviewedAt = DUE_AT.plusDays(3);

        submission.review(ReviewDecision.APPROVED, null, reviewedAt);

        assertThat(submission.getStatus()).isEqualTo(SubmissionStatus.APPROVED);
        assertThat(submission.appliedReward()).isEqualTo(new QuestReward(100, 50));
        assertThat(userQuest.getStatus()).isEqualTo(UserQuestStatus.APPROVED);
        assertThat(userQuest.grantedReward()).contains(new QuestReward(100, 50));
        assertThat(userQuest.getCompletedAt()).isEqualTo(reviewedAt);
    }

    @Test
    void lateRewardIsFixedAtSubmissionNotAtReview() {
        // 하루 지각 제출을 한 달 뒤에 검수해도 감액은 제출 시점의 10% 그대로다.
        Submission submission = submitAt(DUE_AT.plusMinutes(1));

        submission.review(ReviewDecision.APPROVED, null, DUE_AT.plusDays(30));

        assertThat(submission.isLate()).isTrue();
        assertThat(submission.appliedReward()).isEqualTo(new QuestReward(90, 45));
        assertThat(userQuest.grantedReward()).contains(new QuestReward(90, 45));
    }

    @ParameterizedTest
    @EnumSource(value = ReviewDecision.class, names = {"REWORK_REQUESTED", "REJECTED"})
    void decisionsOtherThanApprovalGrantNothing(ReviewDecision decision) {
        Submission submission = submitAt(DUE_AT);

        submission.review(decision, null, DUE_AT.plusDays(1));

        assertThat(submission.getStatus()).isEqualTo(decision.toSubmissionStatus());
        assertThat(submission.appliedReward()).isEqualTo(QuestReward.NONE);
        assertThat(userQuest.getStatus()).isEqualTo(decision.toUserQuestStatus());
        assertThat(userQuest.grantedReward()).isEmpty();
        assertThat(userQuest.getCompletedAt()).isNull();
    }

    @ParameterizedTest
    @EnumSource(ReviewDecision.class)
    void alreadyReviewedSubmissionCannotBeReviewedAgain(ReviewDecision secondDecision) {
        Submission submission = submitAt(DUE_AT);
        submission.review(ReviewDecision.APPROVED, null, DUE_AT.plusDays(1));

        assertThatThrownBy(() -> submission.review(secondDecision, null, DUE_AT.plusDays(2)))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.SUBMISSION_REVIEW_NOT_ALLOWED));
        assertThat(submission.appliedReward()).isEqualTo(new QuestReward(100, 50));
        assertThat(userQuest.getStatus()).isEqualTo(UserQuestStatus.APPROVED);
    }

    @Test
    void reworkRequestMovesTheDueDateOnlyForward() {
        Submission submission = submitAt(DUE_AT);
        LocalDateTime reviewedAt = DUE_AT.plusDays(1);

        submission.review(ReviewDecision.REWORK_REQUESTED, reviewedAt.plusDays(7), reviewedAt);

        assertThat(userQuest.getDueAt()).isEqualTo(reviewedAt.plusDays(7));
    }

    @Test
    void reworkDueDateMustBeAfterTheReviewTime() {
        Submission submission = submitAt(DUE_AT);
        LocalDateTime reviewedAt = DUE_AT.plusDays(1);

        assertThatThrownBy(() -> submission.review(ReviewDecision.REWORK_REQUESTED, reviewedAt, reviewedAt))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.DUE_AT_MUST_BE_FUTURE));
    }

    @Test
    void reworkDueDateIsIgnoredForOtherDecisions() {
        Submission submission = submitAt(DUE_AT);

        submission.review(ReviewDecision.REJECTED, DUE_AT.minusDays(5), DUE_AT.plusDays(1));

        assertThat(userQuest.getDueAt()).isEqualTo(DUE_AT);
    }

    @Test
    void resubmissionAfterApprovalClearsTheGrantedReward() {
        submitAt(DUE_AT).review(ReviewDecision.APPROVED, null, DUE_AT.plusDays(1));

        Submission.submit(userQuest, student, "다시", IMAGES, 2, DUE_AT.plusDays(2));

        assertThat(userQuest.getStatus()).isEqualTo(UserQuestStatus.UNDER_REVIEW);
        assertThat(userQuest.grantedReward()).isEmpty();
    }
}
