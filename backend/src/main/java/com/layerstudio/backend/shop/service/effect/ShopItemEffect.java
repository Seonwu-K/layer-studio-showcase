package com.layerstudio.backend.shop.service.effect;

import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.user.domain.User;
import java.util.Set;

/**
 * 상점 아이템 하나의 효과. 효과 종류마다 구현을 하나씩 두고, 구매 흐름({@code ShopService})은
 * 어떤 효과인지 몰라도 되게 한다. 새 효과는 {@link ShopItemEffectType} 값과 이 인터페이스의 구현을
 * 추가하면 되고, 구매 흐름은 고치지 않는다.
 */
public interface ShopItemEffect {

    ShopItemEffectType type();

    /**
     * 효과를 적용하고, 적용 뒤 수리된 로비 대상 전체를 돌려준다. 적용할 수 없는 상태면
     * {@code BusinessException}을 던지며, 그 경우 아무것도 바꾸지 않는다.
     *
     * @param target 요청에 담긴 수리 대상. 대상을 쓰지 않는 효과는 무시한다.
     */
    Set<LobbyRepairTarget> apply(User user, ShopItem item, LobbyRepairTarget target);

    /**
     * 구매 이력에 남길 수리 대상. 대상을 고르는 효과만 요청 값을 남긴다.
     */
    default LobbyRepairTarget recordedTarget(LobbyRepairTarget requestedTarget) {
        return null;
    }
}
