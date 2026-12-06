package com.layerstudio.backend.shop.service.effect;

import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.lobby.domain.LobbyRepairRecord;
import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.lobby.repository.LobbyRepairRecordRepository;
import com.layerstudio.backend.lobby.service.LobbySceneStateService;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.user.domain.User;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 요청이 고른 로비 대상 하나를 수리한다. 대상이 없거나 이미 수리된 대상이면 거부한다. */
@Component
public class SingleRepairEffect implements ShopItemEffect {

    private final LobbySceneStateService lobbySceneStateService;
    private final LobbyRepairRecordRepository lobbyRepairRecordRepository;

    public SingleRepairEffect(
            LobbySceneStateService lobbySceneStateService,
            LobbyRepairRecordRepository lobbyRepairRecordRepository
    ) {
        this.lobbySceneStateService = lobbySceneStateService;
        this.lobbyRepairRecordRepository = lobbyRepairRecordRepository;
    }

    @Override
    public ShopItemEffectType type() {
        return ShopItemEffectType.SINGLE_REPAIR;
    }

    @Override
    public Set<LobbyRepairTarget> apply(User user, ShopItem item, LobbyRepairTarget target) {
        if (target == null) {
            throw new BusinessException(ErrorCode.SHOP_REPAIR_TARGET_REQUIRED);
        }

        Set<LobbyRepairTarget> repairedTargets = lobbySceneStateService.getRepairedTargets(user.getId());
        if (repairedTargets.contains(target)) {
            throw new BusinessException(ErrorCode.SHOP_REPAIR_TARGET_ALREADY_REPAIRED);
        }

        lobbyRepairRecordRepository.save(new LobbyRepairRecord(user, target));
        repairedTargets.add(target);
        return repairedTargets;
    }

    @Override
    public LobbyRepairTarget recordedTarget(LobbyRepairTarget requestedTarget) {
        return requestedTarget;
    }
}
