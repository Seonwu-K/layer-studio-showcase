package com.layerstudio.backend.userquest.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.quest.domain.QuestTemplate;
import com.layerstudio.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Optional;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "user_quests")
public class UserQuest extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quest_template_id", nullable = false)
    private QuestTemplate questTemplate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by", nullable = false)
    private User assignedBy;

    @Column(name = "assigned_at", nullable = false)
    private LocalDateTime assignedAt;

    @Column(name = "due_at", nullable = false)
    private LocalDateTime dueAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private UserQuestStatus status;

    @Column(name = "assignment_count", nullable = false)
    private int assignmentCount;

    @Column(name = "final_reward_exp")
    private Integer finalRewardExp;

    @Column(name = "final_reward_point")
    private Integer finalRewardPoint;

    @Column(name = "last_submitted_at")
    private LocalDateTime lastSubmittedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    // 마감을 넘긴 미제출 과제에 대해 비비드(NPC) HP 차감을 이미 적용했는지 여부.
    // 조회 시점에 지연 계산하는 방식이라, 같은 과제로 두 번 깎이지 않도록 막는 표시다.
    @Column(name = "sync_rate_penalty_applied", nullable = false)
    @ColumnDefault("false")
    private boolean syncRatePenaltyApplied = false;

    protected UserQuest() {
    }

    private UserQuest(
            User user,
            QuestTemplate questTemplate,
            User assignedBy,
            LocalDateTime assignedAt,
            LocalDateTime dueAt,
            int assignmentCount
    ) {
        this.user = user;
        this.questTemplate = questTemplate;
        this.assignedBy = assignedBy;
        this.assignedAt = assignedAt;
        this.dueAt = dueAt;
        this.status = UserQuestStatus.ASSIGNED;
        this.assignmentCount = assignmentCount;
    }

    /**
     * 과제를 할당한다. 비활성 템플릿은 할당할 수 없고, 마감은 할당 시각보다 뒤여야 한다.
     * 항상 {@code ASSIGNED} 상태로 시작한다.
     */
    public static UserQuest assign(
            User user,
            QuestTemplate questTemplate,
            User assignedBy,
            LocalDateTime assignedAt,
            LocalDateTime dueAt,
            int assignmentCount
    ) {
        if (!questTemplate.isActive()) {
            throw new BusinessException(ErrorCode.QUEST_TEMPLATE_INACTIVE);
        }
        if (!dueAt.isAfter(assignedAt)) {
            throw new BusinessException(ErrorCode.DUE_AT_MUST_BE_FUTURE);
        }

        return new UserQuest(user, questTemplate, assignedBy, assignedAt, dueAt, assignmentCount);
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public QuestTemplate getQuestTemplate() {
        return questTemplate;
    }

    public User getAssignedBy() {
        return assignedBy;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public UserQuestStatus getStatus() {
        return status;
    }

    public int getAssignmentCount() {
        return assignmentCount;
    }

    public Integer getFinalRewardExp() {
        return finalRewardExp;
    }

    public Integer getFinalRewardPoint() {
        return finalRewardPoint;
    }

    public LocalDateTime getLastSubmittedAt() {
        return lastSubmittedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public boolean isSyncRatePenaltyApplied() {
        return syncRatePenaltyApplied;
    }

    public void markSyncRatePenaltyApplied() {
        this.syncRatePenaltyApplied = true;
    }

    public void requireOwnedBy(Long userId) {
        if (!user.getId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 이 사용자가 지금 제출할 수 있는 과제인지 확인한다. 남의 과제이거나 검수 대기 중이면 거부한다.
     */
    public void requireSubmittableBy(Long userId) {
        requireOwnedBy(userId);

        if (status == UserQuestStatus.UNDER_REVIEW) {
            throw new BusinessException(ErrorCode.USER_QUEST_NOT_SUBMITTABLE);
        }
    }

    /**
     * 승인으로 이미 지급된 보상. 승인 상태가 아니면 비어 있다. 재제출 때 회수할 금액을 구하는 데 쓴다.
     */
    public Optional<QuestReward> grantedReward() {
        if (status != UserQuestStatus.APPROVED || finalRewardExp == null || finalRewardPoint == null) {
            return Optional.empty();
        }

        return Optional.of(new QuestReward(finalRewardExp, finalRewardPoint));
    }

    /**
     * 보완 요청과 함께 마감을 다시 잡는다. 새 마감을 주지 않으면 그대로 두고, 준다면 지금보다 뒤여야 한다.
     */
    public void rescheduleDueAt(LocalDateTime dueAt, LocalDateTime now) {
        if (dueAt != null && !dueAt.isAfter(now)) {
            throw new BusinessException(ErrorCode.DUE_AT_MUST_BE_FUTURE);
        }

        extendDueAt(dueAt);
    }

    public void extendDueAt(LocalDateTime dueAt) {
        if (dueAt == null || !dueAt.isAfter(this.dueAt)) {
            return;
        }

        this.dueAt = dueAt;
        // 마감이 실제로 뒤로 밀렸을 때만 "이 마감에 대해서는 아직 제출 안 함"으로 리셋한다.
        // rework인데 마감 연장이 없는 경우(reworkDueAt 미입력)까지 여기서 지워버리면, 원래
        // 마감을 지켜 제출했던 사실이 사라져 다음 조회 때 미제출로 오판되어 잘못 페널티가
        // 걸린다(Codex 리뷰 지적) — 그래서 extendDueAt이 실제로 발생할 때만 리셋한다.
        this.lastSubmittedAt = null;
    }

    public void markSubmitted(LocalDateTime submittedAt) {
        this.status = UserQuestStatus.UNDER_REVIEW;
        this.lastSubmittedAt = submittedAt;
        this.finalRewardExp = null;
        this.finalRewardPoint = null;
        this.completedAt = null;
    }

    public void applyReview(UserQuestStatus status, LocalDateTime reviewedAt, QuestReward reward) {
        this.status = status;

        if (status == UserQuestStatus.APPROVED) {
            this.finalRewardExp = reward.exp();
            this.finalRewardPoint = reward.point();
            this.completedAt = reviewedAt;
        } else {
            this.finalRewardExp = null;
            this.finalRewardPoint = null;
            this.completedAt = null;
        }
        // lastSubmittedAt 리셋은 여기가 아니라 extendDueAt()에서, 마감이 실제로 뒤로
        // 밀렸을 때만 한다 — reworkDueAt 없이 반려된 경우까지 여기서 지우면, 원래 마감을
        // 지켜 제출했던 사실이 사라져 오히려 잘못 페널티가 걸린다(Codex 리뷰 지적).
    }
}
