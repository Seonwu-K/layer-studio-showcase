package com.layerstudio.backend.shop.service.effect;

import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 효과 종류별 구현을 찾아준다. 구현이 빠지거나 겹친 효과 종류가 있으면 애플리케이션이 뜨지 않는다.
 * 구매 요청이 들어온 뒤에야 "처리할 수 없는 효과"로 실패하는 대신, 배포 전에 드러나게 하기 위해서다.
 */
@Component
public class ShopItemEffects {

    private final Map<ShopItemEffectType, ShopItemEffect> effectsByType = new EnumMap<>(ShopItemEffectType.class);

    public ShopItemEffects(List<ShopItemEffect> effects) {
        for (ShopItemEffect effect : effects) {
            ShopItemEffect duplicate = effectsByType.put(effect.type(), effect);
            if (duplicate != null) {
                throw new IllegalStateException("shop item effect is implemented twice: " + effect.type());
            }
        }

        Set<ShopItemEffectType> missing = EnumSet.allOf(ShopItemEffectType.class);
        missing.removeAll(effectsByType.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("shop item effect has no implementation: " + missing);
        }
    }

    public ShopItemEffect of(ShopItemEffectType type) {
        return effectsByType.get(type);
    }
}
