package com.layerstudio.backend.point.service;

import com.layerstudio.backend.point.domain.PointLedgerEntry;
import com.layerstudio.backend.point.domain.PointLedgerReason;
import com.layerstudio.backend.point.domain.PointLedgerRefType;
import com.layerstudio.backend.point.repository.PointLedgerRepository;
import com.layerstudio.backend.user.domain.User;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 포인트 잔액을 바꾸는 유일한 진입점 (#66, ADR-011).
 *
 * 잔액 변경과 원장 기록을 한 메서드 안에서 함께 한다. 둘이 따로 움직이면 하나를 빠뜨리는 순간
 * `SUM(delta) = users.point`가 조용히 갈린다.
 *
 * 호출자는 **`UserRepository.findByIdForUpdate()`로 잠근 User**를 넘겨야 한다. 같은 사용자의 잔액
 * 변경은 그 락으로 직렬화되고, 변경은 엔티티 dirty checking으로 반영된다(`@Version`도 함께 오른다).
 * 잔액 부족 검증은 호출자의 몫이다. 여기서는 음수가 되려는 시도를 예외로 드러내기만 한다.
 *
 * 금액이 0이면 아무것도 하지 않는다. 보상 0인 승인 같은 경우 원장에 빈 행을 남기지 않는다.
 *
 * 다른 도메인(제출, 상점)의 엔티티 대신 id를 받는다. 이 패키지가 그 도메인을 알면 서로를 참조하는
 * 순환이 생긴다.
 */
@Service
public class PointLedgerService {

    private final PointLedgerRepository pointLedgerRepository;

    public PointLedgerService(PointLedgerRepository pointLedgerRepository) {
        this.pointLedgerRepository = pointLedgerRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void grantQuestReward(User lockedUser, Long approvedSubmissionId, int point, LocalDateTime occurredAt) {
        record(lockedUser, point, PointLedgerReason.QUEST_REWARD,
                PointLedgerRefType.SUBMISSION, approvedSubmissionId, occurredAt);
    }

    /**
     * 승인된 퀘스트를 재제출할 때 그 승인으로 받은 보상을 회수한다. 참조는 새 제출이 아니라 **보상을
     * 받았던 제출**이다 — 지급 행과 같은 ref라서, 제출 하나당 지급 한 번·회수 한 번을 DB unique 제약이
     * 보장한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void clawBackQuestReward(User lockedUser, Long rewardedSubmissionId, int point, LocalDateTime occurredAt) {
        record(lockedUser, -point, PointLedgerReason.REWARD_CLAWBACK,
                PointLedgerRefType.SUBMISSION, rewardedSubmissionId, occurredAt);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void chargeShopPurchase(User lockedUser, Long purchaseRecordId, int price, LocalDateTime occurredAt) {
        record(lockedUser, -price, PointLedgerReason.SHOP_PURCHASE,
                PointLedgerRefType.SHOP_PURCHASE_RECORD, purchaseRecordId, occurredAt);
    }

    private void record(
            User lockedUser,
            int delta,
            PointLedgerReason reason,
            PointLedgerRefType refType,
            Long refId,
            LocalDateTime occurredAt
    ) {
        if (delta == 0) {
            return;
        }

        lockedUser.changePoint(delta);
        pointLedgerRepository.save(new PointLedgerEntry(lockedUser, delta, reason, refType, refId, occurredAt));
    }
}
