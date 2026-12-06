package com.layerstudio.backend.submission.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.userquest.domain.UserQuest;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Entity
@Table(name = "submissions")
public class Submission extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_quest_id", nullable = false)
    private UserQuest userQuest;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "submitted_by", nullable = false)
    private User submittedBy;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SubmissionStatus status;

    @Column(name = "submission_round", nullable = false)
    private int submissionRound;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Embedded
    private LatePenalty latePenalty;

    @Column(name = "reward_exp_applied")
    private Integer rewardExpApplied;

    @Column(name = "reward_point_applied")
    private Integer rewardPointApplied;

    @OneToMany(mappedBy = "submission", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SubmissionImage> images = new ArrayList<>();

    protected Submission() {
    }

    private Submission(
            UserQuest userQuest,
            User submittedBy,
            String description,
            int submissionRound,
            LocalDateTime submittedAt
    ) {
        this.userQuest = userQuest;
        this.submittedBy = submittedBy;
        this.description = description;
        this.status = SubmissionStatus.PENDING;
        this.submissionRound = submissionRound;
        this.submittedAt = submittedAt;
        this.latePenalty = LatePenalty.of(userQuest.getDueAt(), submittedAt);
    }

    /**
     * 과제에 새 회차를 제출한다. 제출할 수 있는 과제인지는 과제가 스스로 판단하고, 지각 감액은
     * 이 시점의 마감과 제출 시각으로 확정한다. 항상 검수 대기 상태로 시작한다.
     */
    public static Submission submit(
            UserQuest userQuest,
            User submitter,
            String description,
            List<String> imageUrls,
            int submissionRound,
            LocalDateTime submittedAt
    ) {
        userQuest.requireSubmittableBy(submitter.getId());

        Submission submission = new Submission(userQuest, submitter, description, submissionRound, submittedAt);
        submission.attachImages(imageUrls);
        userQuest.markSubmitted(submittedAt);
        return submission;
    }

    // 제출을 만들 때 한 번만 호출된다. 제출한 뒤에는 이미지를 바꿀 수 없다.
    private void attachImages(List<String> imageUrls) {
        for (int index = 0; index < imageUrls.size(); index++) {
            images.add(new SubmissionImage(this, imageUrls.get(index), index));
        }
    }

    /**
     * 검수 결과를 반영한다. 검수 대기 중인 제출만 검수할 수 있고, 승인 보상은 제출 때 확정한
     * 지각 감액을 적용해 여기서 계산한다. 과제의 상태·보상·보완 마감도 함께 맞춘다.
     */
    public void review(ReviewDecision decision, LocalDateTime reworkDueAt, LocalDateTime reviewedAt) {
        if (status != SubmissionStatus.PENDING) {
            throw new BusinessException(ErrorCode.SUBMISSION_REVIEW_NOT_ALLOWED);
        }

        QuestReward reward = QuestReward.NONE;
        if (decision == ReviewDecision.APPROVED) {
            reward = latePenalty.applyTo(userQuest.getQuestTemplate().reward());
        }

        this.status = decision.toSubmissionStatus();
        this.reviewedAt = reviewedAt;
        this.rewardExpApplied = reward.exp();
        this.rewardPointApplied = reward.point();

        userQuest.applyReview(decision.toUserQuestStatus(), reviewedAt, reward);
        if (decision == ReviewDecision.REWORK_REQUESTED) {
            userQuest.rescheduleDueAt(reworkDueAt, reviewedAt);
        }
    }

    public void requireSubmittedBy(Long userId) {
        if (!submittedBy.getId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    public boolean isApproved() {
        return status == SubmissionStatus.APPROVED;
    }

    /**
     * 이 제출에 실제로 지급된 보상. 승인되지 않은 제출은 보상이 없다.
     */
    public QuestReward appliedReward() {
        if (!isApproved()) {
            return QuestReward.NONE;
        }

        return new QuestReward(rewardExpApplied, rewardPointApplied);
    }

    public Long getId() {
        return id;
    }

    public UserQuest getUserQuest() {
        return userQuest;
    }

    public User getSubmittedBy() {
        return submittedBy;
    }

    public String getDescription() {
        return description;
    }

    public SubmissionStatus getStatus() {
        return status;
    }

    public int getSubmissionRound() {
        return submissionRound;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public boolean isLate() {
        return latePenalty.isLate();
    }

    public double getPenaltyRate() {
        return latePenalty.getRate();
    }

    public Integer getRewardExpApplied() {
        return rewardExpApplied;
    }

    public Integer getRewardPointApplied() {
        return rewardPointApplied;
    }

    public List<String> getImageUrls() {
        return images.stream()
                .sorted(Comparator.comparingInt(SubmissionImage::getSortOrder))
                .map(SubmissionImage::getImageUrl)
                .toList();
    }
}
