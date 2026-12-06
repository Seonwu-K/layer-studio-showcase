package com.layerstudio.backend.shop.service.effect;

import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.lobby.service.LobbySceneStateService;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.user.domain.User;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 비비드 HP를 아이템의 회복량만큼 올린다. 이미 가득 찼으면 포인트 낭비를 막기 위해 거부한다. */
@Component
public class HpPotionEffect implements ShopItemEffect {

    private final LobbySceneStateService lobbySceneStateService;

    public HpPotionEffect(LobbySceneStateService lobbySceneStateService) {
        this.lobbySceneStateService = lobbySceneStateService;
    }

    @Override
    public ShopItemEffectType type() {
        return ShopItemEffectType.HP_POTION;
    }

    @Override
    public Set<LobbyRepairTarget> apply(User user, ShopItem item, LobbyRepairTarget target) {
        if (user.isSyncRateFull()) {
            throw new BusinessException(ErrorCode.SHOP_SYNC_RATE_ALREADY_FULL);
        }

        user.increaseSyncRate(item.getEffectValue());
        return lobbySceneStateService.getRepairedTargets(user.getId());
    }
}
