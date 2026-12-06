package com.layerstudio.backend.submission.service;

import com.layerstudio.backend.file.service.IssuedImageUrls;
import com.layerstudio.backend.archive.domain.Archive;
import com.layerstudio.backend.archive.repository.ArchiveRepository;
import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.feedback.domain.Feedback;
import com.layerstudio.backend.feedback.repository.FeedbackRepository;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.submission.domain.Submission;
import com.layerstudio.backend.submission.dto.ArchiveReviewResponse;
import com.layerstudio.backend.submission.dto.AdminSubmissionListItemResponse;
import com.layerstudio.backend.submission.dto.AdminSubmissionListResponse;
import com.layerstudio.backend.submission.dto.FeedbackResponse;
import com.layerstudio.backend.submission.dto.ReviewSubmissionRequest;
import com.layerstudio.backend.submission.dto.ReviewSubmissionResponse;
import com.layerstudio.backend.submission.dto.SubmissionDetailResponse;
import com.layerstudio.backend.submission.repository.SubmissionRepository;
import com.layerstudio.backend.point.service.PointLedgerService;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import com.layerstudio.backend.userquest.service.NpcHpPenaltyService;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AdminSubmissionReviewService {

    private final IssuedImageUrls issuedImageUrls;
    private final SubmissionRepository submissionRepository;
    private final UserRepository userRepository;
    private final FeedbackRepository feedbackRepository;
    private final ArchiveRepository archiveRepository;
    private final NpcHpPenaltyService npcHpPenaltyService;
    private final PointLedgerService pointLedgerService;

    public AdminSubmissionReviewService(
            SubmissionRepository submissionRepository,
            UserRepository userRepository,
            FeedbackRepository feedbackRepository,
            ArchiveRepository archiveRepository,
            NpcHpPenaltyService npcHpPenaltyService,
            PointLedgerService pointLedgerService,
            IssuedImageUrls issuedImageUrls
    ) {
        this.issuedImageUrls = issuedImageUrls;
        this.submissionRepository = submissionRepository;
        this.userRepository = userRepository;
        this.feedbackRepository = feedbackRepository;
        this.archiveRepository = archiveRepository;
        this.npcHpPenaltyService = npcHpPenaltyService;
        this.pointLedgerService = pointLedgerService;
    }

    @Transactional
    public ReviewSubmissionResponse review(
            Long submissionId,
            ReviewSubmissionRequest request,
            AuthenticatedUser authenticatedUser
    ) {
        // 요청 값만으로 판정할 수 있는 검증이라 락과 상태 변경보다 먼저 한다(#220).
        if (request.feedback() != null) {
            issuedImageUrls.requireIssued(request.feedback().imageUrls());
        }

        // 로그인/대시보드/상점 등 다른 진입 경로는 User를 먼저 잠그고 UserQuest/Submission을
        // 나중에 건드리는데, 여기서 Submission(및 join된 UserQuest)을 먼저 잠그면 두 경로가
        // 서로 반대 순서로 대기해 Postgres 데드락이 날 수 있다(Codex 리뷰 지적). User를
        // UserQuest/Submission보다 먼저 잠그기 위해 제출자 id가 필요한데, 엔티티 전체를 join
        // fetch로 미리 불러오면 그 User가 락 없이 영속성 컨텍스트에 먼저 적재되어 버려서
        // (Codex 리뷰 지적) 이후 findByIdForUpdate가 필드를 refresh하지 않는 문제가 생긴다.
        // User 엔티티를 전혀 로드하지 않는 scalar 조회로 id만 확인한다.
        Long submitterId = submissionRepository.findSubmittedByIdBySubmissionId(submissionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBMISSION_NOT_FOUND));
        User submitter = userRepository.findByIdForUpdate(submitterId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));

        // rework 처리(extendDueAt)가 lastSubmittedAt을 리셋하기 전에, 지금까지 밀린 마감
        // HP 페널티를 먼저 확정한다 — 그래야 이 리뷰로 지각 제출 사실이 사라지지 않는다
        // (Codex 리뷰 지적).
        npcHpPenaltyService.applyOverduePenalties(submitter);

        Submission submission = submissionRepository.findWithDetailsByIdForUpdate(submissionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBMISSION_NOT_FOUND));
        User admin = userRepository.findById(authenticatedUser.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));

        // 검수 가능 여부, 보상 계산, 과제 상태와 보완 마감까지 제출물이 스스로 맞춘다.
        LocalDateTime reviewedAt = LocalDateTime.now();
        submission.review(request.decision(), request.reworkDueAt(), reviewedAt);

        createFeedbackIfNeeded(submission, admin, request);
        Archive archive = createArchiveIfNeeded(submission, request);

        ReviewSubmissionResponse response = ReviewSubmissionResponse.from(
                submission,
                submission.getUserQuest().getStatus(),
                archive == null ? null : ArchiveReviewResponse.from(archive)
        );

        if (submission.isApproved()) {
            // submitter는 위에서 findByIdForUpdate로 잠근 엔티티다. submission.getSubmittedBy()도 같은
            // 영속성 컨텍스트의 같은 인스턴스라, 잠근 쪽을 명시적으로 넘긴다.
            QuestReward reward = submission.appliedReward();
            submitter.changeExp(reward.exp());
            pointLedgerService.grantQuestReward(submitter, submission.getId(), reward.point(), reviewedAt);
        }

        return response;
    }

    public AdminSubmissionListResponse getList() {
        return AdminSubmissionListResponse.from(
                submissionRepository.findAllForAdminList().stream()
                        .map(AdminSubmissionListItemResponse::from)
                        .toList()
        );
    }

    public SubmissionDetailResponse getDetail(Long submissionId) {
        Submission submission = submissionRepository.findWithDetailsById(submissionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBMISSION_NOT_FOUND));

        FeedbackResponse feedback = feedbackRepository.findBySubmissionId(submissionId)
                .map(FeedbackResponse::from)
                .orElse(null);

        return SubmissionDetailResponse.from(submission, feedback);
    }

    private void createFeedbackIfNeeded(
            Submission submission,
            User admin,
            ReviewSubmissionRequest request
    ) {
        if (request.feedback() == null) {
            return;
        }

        boolean hasContent = request.feedback().content() != null && !request.feedback().content().isBlank();
        boolean hasImages = request.feedback().imageUrls() != null && !request.feedback().imageUrls().isEmpty();
        if (!hasContent && !hasImages) {
            return;
        }

        Feedback feedback = new Feedback(submission, admin, request.feedback().content());
        if (request.feedback().imageUrls() != null) {
            feedback.replaceImages(request.feedback().imageUrls());
        }
        feedbackRepository.save(feedback);
    }

    private Archive createArchiveIfNeeded(Submission submission, ReviewSubmissionRequest request) {
        if (!submission.isApproved()) {
            return null;
        }

        if (request.archive() == null || !request.archive().isPublic()) {
            return null;
        }

        Archive archive = new Archive(
                submission,
                submission.getSubmittedBy(),
                submission.getUserQuest().getQuestTemplate().getTitle(),
                submission.getDescription(),
                submission.getImageUrls().isEmpty() ? null : submission.getImageUrls().get(0),
                true,
                submission.getReviewedAt()
        );
        archive.replaceImages(submission.getImageUrls());
        return archiveRepository.save(archive);
    }
}
