package com.layerstudio.backend.submission.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.quest.domain.QuestDifficulty;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.quest.domain.QuestTemplate;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.userquest.domain.UserQuest;
import com.layerstudio.backend.userquest.domain.UserQuestStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 제출·승인·보완 요청·반려를 임의의 순서로 섞어 실행해도 과제 하나의 상태와 보상이 어긋나지 않는지 확인한다.
 * 거부되는 동작(검수 대기 중 재제출, 검수할 제출이 없는 검수)도 섞여 들어가며, 거부는 아무것도 바꾸지 않아야 한다.
 * 불변식 QUEST-001, QUEST-002, REWARD-003.
 */
class SubmissionLifecycleProperties {

    private static final LocalDateTime ASSIGNED_AT = LocalDateTime.of(2026, 9, 1, 9, 0);
    private static final LocalDateTime DUE_AT = LocalDateTime.of(2026, 9, 3, 18, 0);
    private static final QuestReward FULL_REWARD = new QuestReward(100, 50);

    enum Action { SUBMIT, APPROVE, REQUEST_REWORK, REJECT }

    record Step(Action action, int minutesLater) { }

    @Provide
    Arbitrary<List<Step>> steps() {
        Arbitrary<Step> step = Combinators.combine(
                Arbitraries.of(Action.class),
                Arbitraries.integers().between(1, 3 * 24 * 60)
        ).as(Step::new);
        return step.list().ofMaxSize(40);
    }

    @Property
    void questStateAndRewardStayConsistentUnderAnyOrderOfActions(@ForAll("steps") List<Step> steps) {
        User student = student();
        UserQuest quest = UserQuest.assign(
                student,
                new QuestTemplate("과제", "설명", true, QuestDifficulty.EASY, "SKETCH",
                        FULL_REWARD.exp(), FULL_REWARD.point(), student),
                student, ASSIGNED_AT, DUE_AT, 1);
        List<Submission> submissions = new ArrayList<>();
        // 서비스가 원장에 남기는 것과 같은 방식으로, 이 과제에서 순지급된 보상을 따로 센다.
        int netExp = 0;
        int netPoint = 0;
        LocalDateTime now = ASSIGNED_AT;

        for (Step step : steps) {
            now = now.plusMinutes(step.minutesLater());
            Submission latest = submissions.isEmpty() ? null : submissions.get(submissions.size() - 1);
            String before = snapshot(quest, submissions);

            try {
                if (step.action() == Action.SUBMIT) {
                    Optional<QuestReward> toClawBack = quest.grantedReward();
                    submissions.add(Submission.submit(
                            quest, student, "설명", List.of("/uploads/a.png"), submissions.size() + 1, now));
                    netExp -= toClawBack.map(QuestReward::exp).orElse(0);
                    netPoint -= toClawBack.map(QuestReward::point).orElse(0);
                } else if (latest != null) {
                    latest.review(decisionOf(step.action()), null, now);
                    netExp += latest.appliedReward().exp();
                    netPoint += latest.appliedReward().point();
                }
            } catch (BusinessException rejected) {
                // 거부된 동작은 아무것도 바꾸지 않는다.
                assertThat(snapshot(quest, submissions)).isEqualTo(before);
            }

            assertConsistent(quest, submissions, netExp, netPoint);
        }
    }

    private void assertConsistent(UserQuest quest, List<Submission> submissions, int netExp, int netPoint) {
        if (submissions.isEmpty()) {
            assertThat(quest.getStatus()).isEqualTo(UserQuestStatus.ASSIGNED);
            return;
        }

        Submission latest = submissions.get(submissions.size() - 1);
        // 과제 상태는 항상 최신 제출의 상태와 짝이 맞는다.
        String expectedQuestStatus = latest.getStatus() == SubmissionStatus.PENDING
                ? UserQuestStatus.UNDER_REVIEW.name()
                : latest.getStatus().name();
        assertThat(quest.getStatus().name()).isEqualTo(expectedQuestStatus);

        // 검수 대기 중인 제출은 최신 회차 하나뿐이다.
        assertThat(submissions.subList(0, submissions.size() - 1))
                .noneMatch(submission -> submission.getStatus() == SubmissionStatus.PENDING);

        // 과제가 보상을 갖고 있다면 승인된 최신 제출의 보상과 같고, 원래 보상을 넘지 않는다.
        QuestReward held = quest.grantedReward().orElse(QuestReward.NONE);
        assertThat(held).isEqualTo(latest.appliedReward());
        assertThat(held.exp()).isBetween(0, FULL_REWARD.exp());
        assertThat(held.point()).isBetween(0, FULL_REWARD.point());

        // 지급과 회수를 모두 더한 순지급액은 지금 과제가 가진 보상과 같다. 재제출을 반복해도 불어나지 않는다.
        assertThat(new QuestReward(netExp, netPoint)).isEqualTo(held);
    }

    private static String snapshot(UserQuest quest, List<Submission> submissions) {
        StringBuilder snapshot = new StringBuilder()
                .append(quest.getStatus()).append('|').append(quest.getDueAt()).append('|')
                .append(quest.grantedReward()).append('|').append(quest.getLastSubmittedAt());
        for (Submission submission : submissions) {
            snapshot.append('|').append(submission.getStatus()).append(submission.appliedReward())
                    .append(submission.getReviewedAt());
        }
        return snapshot.toString();
    }

    private static ReviewDecision decisionOf(Action action) {
        return switch (action) {
            case APPROVE -> ReviewDecision.APPROVED;
            case REQUEST_REWORK -> ReviewDecision.REWORK_REQUESTED;
            case REJECT -> ReviewDecision.REJECTED;
            case SUBMIT -> throw new IllegalArgumentException("not a review action");
        };
    }

    private static User student() {
        User user = new User(
                "student@example.com", "encoded", "Student", "student", null,
                UserRole.STUDENT, UserStatus.APPROVED, 100, 0, 0);
        ReflectionTestUtils.setField(user, "id", 1L);
        return user;
    }
}
