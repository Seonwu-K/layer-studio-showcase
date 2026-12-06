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
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 아직 수리되지 않은 로비 대상을 모두 수리한다. 남은 대상이 없으면 포인트 낭비를 막기 위해 거부한다. */
@Component
public class FullRepairEffect implements ShopItemEffect {

    private final LobbySceneStateService lobbySceneStateService;
    private final LobbyRepairRecordRepository lobbyRepairRecordRepository;

    public FullRepairEffect(
            LobbySceneStateService lobbySceneStateService,
            LobbyRepairRecordRepository lobbyRepairRecordRepository
    ) {
        this.lobbySceneStateService = lobbySceneStateService;
        this.lobbyRepairRecordRepository = lobbyRepairRecordRepository;
    }

    @Override
    public ShopItemEffectType type() {
        return ShopItemEffectType.FULL_REPAIR;
    }

    @Override
    public Set<LobbyRepairTarget> apply(User user, ShopItem item, LobbyRepairTarget target) {
        Set<LobbyRepairTarget> repairedTargets = lobbySceneStateService.getRepairedTargets(user.getId());
        if (repairedTargets.size() == LobbyRepairTarget.values().length) {
            throw new BusinessException(ErrorCode.SHOP_NOTHING_TO_REPAIR);
        }

        for (LobbyRepairTarget each : LobbyRepairTarget.values()) {
            if (!repairedTargets.contains(each)) {
                lobbyRepairRecordRepository.save(new LobbyRepairRecord(user, each));
            }
        }

        return EnumSet.allOf(LobbyRepairTarget.class);
    }
}
