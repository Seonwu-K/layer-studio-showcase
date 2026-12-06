package com.layerstudio.backend.userquest.service;

import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.userquest.domain.UserQuest;
import com.layerstudio.backend.userquest.repository.UserQuestRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비비드(NPC) HP(= User.syncRate) 감소를 배치 스케줄러 없이 조회 시점에 지연 계산한다.
 * 로그인 세션 확인, 대시보드 조회처럼 사용자가 실제로 접속하는 시점에 호출되며,
 * 그 사이 접속이 없었던 기간의 페널티는 다음 접속 때 한꺼번에 반영된다.
 */
@Service
public class NpcHpPenaltyService {

    private static final int OVERDUE_PENALTY = 5;

    private final UserQuestRepository userQuestRepository;
    private final EntityManager entityManager;

    public NpcHpPenaltyService(UserQuestRepository userQuestRepository, EntityManager entityManager) {
        this.userQuestRepository = userQuestRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public void applyOverduePenalties(User user) {
        LocalDateTime now = LocalDateTime.now();
        if (userQuestRepository.findOverdueUnpenalizedUserQuests(user.getId(), now).isEmpty()) {
            return;
        }

        // 상점 구매(ShopService.purchase)도 User 행을 비관적 락으로 잠그므로, 여기서도 락을 잡아야
        // 두 쓰기 경로가 서로의 변경을 덮어쓰지 않는다.
        //
        // 호출자는 보통 락 없이 User를 먼저 읽는다. 그 인스턴스에 락 조회(findByIdForUpdate)를 걸면
        // Hibernate가 읽어 둔 버전과 비교하므로, 락을 기다리는 동안 다른 요청이 페널티를 적용했을 때
        // 버전 충돌로 요청이 500이 된다. 락과 다시 읽기를 한 번에 하고, 대상도 락 안에서 다시 고른다.
        entityManager.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        List<UserQuest> overdueUserQuests = userQuestRepository
                .findOverdueUnpenalizedUserQuests(user.getId(), now);

        for (UserQuest userQuest : overdueUserQuests) {
            user.decreaseSyncRate(OVERDUE_PENALTY, now);
            userQuest.markSyncRatePenaltyApplied();
        }
    }
}
