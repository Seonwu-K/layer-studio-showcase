package com.layerstudio.backend.submission.service;

import com.layerstudio.backend.file.service.FileStorage;
import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.feedback.domain.Feedback;
import com.layerstudio.backend.feedback.repository.FeedbackRepository;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.submission.domain.Submission;
import com.layerstudio.backend.submission.dto.CreateSubmissionRequest;
import com.layerstudio.backend.submission.dto.CreateSubmissionResponse;
import com.layerstudio.backend.submission.dto.FeedbackResponse;
import com.layerstudio.backend.submission.dto.SubmissionDetailResponse;
import com.layerstudio.backend.submission.dto.SubmissionHistoryItemResponse;
import com.layerstudio.backend.submission.dto.SubmissionHistoryResponse;
import com.layerstudio.backend.submission.repository.SubmissionRepository;
import com.layerstudio.backend.point.service.PointLedgerService;
import com.layerstudio.backend.quest.domain.QuestReward;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import com.layerstudio.backend.userquest.domain.UserQuest;
import com.layerstudio.backend.userquest.repository.UserQuestRepository;
import com.layerstudio.backend.userquest.service.NpcHpPenaltyService;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SubmissionService {

    private final SubmissionRepository submissionRepository;
    private final UserQuestRepository userQuestRepository;
    private final UserRepository userRepository;
    private final FeedbackRepository feedbackRepository;
    private final NpcHpPenaltyService npcHpPenaltyService;
    private final PointLedgerService pointLedgerService;
    private final FileStorage fileStorage;

    public SubmissionService(
            SubmissionRepository submissionRepository,
            UserQuestRepository userQuestRepository,
            UserRepository userRepository,
            FeedbackRepository feedbackRepository,
            NpcHpPenaltyService npcHpPenaltyService,
            PointLedgerService pointLedgerService,
            FileStorage fileStorage
    ) {
        this.submissionRepository = submissionRepository;
        this.userQuestRepository = userQuestRepository;
        this.userRepository = userRepository;
        this.feedbackRepository = feedbackRepository;
        this.npcHpPenaltyService = npcHpPenaltyService;
        this.pointLedgerService = pointLedgerService;
        this.fileStorage = fileStorage;
    }

    @Transactional
    public CreateSubmissionResponse create(
            Long userQuestId,
            CreateSubmissionRequest request,
            AuthenticatedUser authenticatedUser
    ) {
        validateImages(request.imageUrls());

        // 로그인/대시보드/상점 등 다른 진입 경로는 User를 먼저 잠그고 UserQuest를 나중에
        // 건드리는데, 여기서 UserQuest를 먼저 잠그면 두 경로가 서로 반대 순서로 대기해
        // Postgres 데드락이 날 수 있다(Codex 리뷰 지적). 아래에서 재제출 시 이전 보상을
        // 회수하는 로직도 User 잔액을 읽고 쓰므로, "페널티가 있을 때만" 조건부로 잠그는 게
        // 아니라 처음부터 무조건 잠가야 한다(같은 트랜잭션에서 이미 보유한 락을 다시 요청하는
        // 것은 안전하므로 applyOverduePenalties 내부의 추가 락 시도는 그냥 통과된다).
        User user = userRepository.findByIdForUpdate(authenticatedUser.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));

        // 지각 사실이 markSubmitted()로 덮어써지기 전에, 이 유저의 밀린 마감 HP 페널티를
        // 먼저 확정한다 — 그래야 이번 제출로 lastSubmittedAt이 바뀌어도 지각 사실이 사라지지
        // 않는다(Codex 리뷰 지적).
        npcHpPenaltyService.applyOverduePenalties(user);

        UserQuest userQuest = userQuestRepository.findByIdForUpdate(userQuestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_QUEST_NOT_FOUND));

        // 제출 가능 여부는 Submission.submit도 다시 확인한다. 여기서 먼저 묻는 이유는, 남의 과제에
        // 대해 아래 회수 가능 여부를 계산해 엉뚱한 409를 돌려주지 않기 위해서다.
        userQuest.requireSubmittableBy(user.getId());

        // 이전 보상을 잔액 부족으로 일부만 회수하고 넘어가면, "포인트 소비 → 재제출 → 재승인"을
        // 반복해 EXP/포인트를 무한정 중복 획득할 수 있다(Codex 리뷰 지적 — Math.min으로 자르는
        // 방식은 회수 못 한 만큼이 매 사이클 순증가하므로 이 경로를 닫지 못함). 전액 회수 가능한
        // 경우에만 재제출을 허용해 이 경로 자체를 막는다.
        Optional<QuestReward> rewardToClawBack = userQuest.grantedReward();
        if (rewardToClawBack.isPresent()
                && !user.canPayBack(rewardToClawBack.get().exp(), rewardToClawBack.get().point())) {
            throw new BusinessException(ErrorCode.SUBMISSION_REWARD_CLAWBACK_INSUFFICIENT_BALANCE);
        }

        // 회수 원장 행은 "보상을 받았던 제출"을 참조한다. 승인 상태의 퀘스트에서는 마지막 회차 제출이
        // 곧 그 승인된 제출이다(승인 뒤에는 재제출 전까지 새 제출이 생기지 않는다). 새 제출을 저장하기
        // 전에 찾아둬야 한다.
        Long rewardedSubmissionId = null;
        if (rewardToClawBack.isPresent()) {
            rewardedSubmissionId = findRewardedSubmissionId(userQuestId);
        }

        int submissionRound = submissionRepository.countByUserQuestId(userQuestId) + 1;
        LocalDateTime submittedAt = LocalDateTime.now();

        Submission savedSubmission = submissionRepository.save(Submission.submit(
                userQuest,
                user,
                request.description(),
                request.imageUrls(),
                submissionRound,
                submittedAt
        ));
        CreateSubmissionResponse response = CreateSubmissionResponse.from(savedSubmission);

        if (rewardedSubmissionId != null) {
            QuestReward reward = rewardToClawBack.get();
            user.changeExp(-reward.exp());
            pointLedgerService.clawBackQuestReward(user, rewardedSubmissionId, reward.point(), submittedAt);
        }

        return response;
    }

    private Long findRewardedSubmissionId(Long userQuestId) {
        Submission latest = submissionRepository.findTopByUserQuestIdOrderBySubmissionRoundDesc(userQuestId)
                .orElseThrow(() -> new IllegalStateException(
                        "approved user quest has no submission: userQuestId=" + userQuestId));

        if (!latest.isApproved()) {
            throw new IllegalStateException(
                    "latest submission of approved user quest is not approved: submissionId=" + latest.getId());
        }

        return latest.getId();
    }

    public SubmissionHistoryResponse getHistory(Long userQuestId, AuthenticatedUser authenticatedUser) {
        UserQuest userQuest = userQuestRepository.findById(userQuestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_QUEST_NOT_FOUND));

        userQuest.requireOwnedBy(authenticatedUser.id());

        List<Submission> submissions = submissionRepository.findByUserQuestIdOrderBySubmissionRoundAsc(userQuestId);
        int latestRound = submissions.stream()
                .mapToInt(Submission::getSubmissionRound)
                .max()
                .orElse(0);

        Map<Long, FeedbackResponse> feedbackBySubmissionId = new HashMap<>();
        if (!submissions.isEmpty()) {
            List<Long> submissionIds = submissions.stream().map(Submission::getId).toList();
            for (Feedback feedback : feedbackRepository.findWithImagesBySubmissionIdIn(submissionIds)) {
                feedbackBySubmissionId.put(feedback.getSubmission().getId(), FeedbackResponse.from(feedback));
            }
        }

        List<SubmissionHistoryItemResponse> items = submissions.stream()
                .map(submission -> SubmissionHistoryItemResponse.from(
                        submission,
                        submission.getSubmissionRound() == latestRound,
                        feedbackBySubmissionId.get(submission.getId())
                ))
                .toList();

        return SubmissionHistoryResponse.from(items);
    }

    public SubmissionDetailResponse getDetail(Long submissionId, AuthenticatedUser authenticatedUser) {
        Submission submission = submissionRepository.findWithDetailsById(submissionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBMISSION_NOT_FOUND));

        submission.requireSubmittedBy(authenticatedUser.id());

        return SubmissionDetailResponse.from(submission, findFeedbackResponse(submissionId));
    }

    private FeedbackResponse findFeedbackResponse(Long submissionId) {
        return feedbackRepository.findBySubmissionId(submissionId)
                .map(FeedbackResponse::from)
                .orElse(null);
    }

    private void validateImages(List<String> imageUrls) {
        if (imageUrls == null || imageUrls.isEmpty()) {
            throw new BusinessException(ErrorCode.MINIMUM_IMAGE_REQUIRED);
        }
        // 파일 API가 발급한 URL만 받는다(#220). 판정 기준은 MyProfileService의 프로필 이미지와 같다.
        if (!imageUrls.stream().allMatch(fileStorage::isIssuedUrl)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }
}
