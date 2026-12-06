package com.layerstudio.backend.shop.service.effect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.user.domain.User;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShopItemEffectsTest {

    private static ShopItemEffect effectOf(ShopItemEffectType type) {
        return new ShopItemEffect() {
            @Override
            public ShopItemEffectType type() {
                return type;
            }

            @Override
            public Set<LobbyRepairTarget> apply(User user, ShopItem item, LobbyRepairTarget target) {
                return EnumSet.noneOf(LobbyRepairTarget.class);
            }
        };
    }

    private static List<ShopItemEffect> oneEffectPerType() {
        return Arrays.stream(ShopItemEffectType.values()).map(ShopItemEffectsTest::effectOf).toList();
    }

    @Test
    void findsTheEffectRegisteredForEachType() {
        List<ShopItemEffect> effects = oneEffectPerType();
        ShopItemEffects registry = new ShopItemEffects(effects);

        for (ShopItemEffect effect : effects) {
            assertThat(registry.of(effect.type())).isSameAs(effect);
        }
    }

    @Test
    void refusesToStartWhenAnEffectTypeHasNoImplementation() {
        List<ShopItemEffect> withoutFullRepair = oneEffectPerType().stream()
                .filter(effect -> effect.type() != ShopItemEffectType.FULL_REPAIR)
                .toList();

        assertThatThrownBy(() -> new ShopItemEffects(withoutFullRepair))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FULL_REPAIR");
    }

    @Test
    void refusesToStartWhenAnEffectTypeIsImplementedTwice() {
        List<ShopItemEffect> duplicated = new java.util.ArrayList<>(oneEffectPerType());
        duplicated.add(effectOf(ShopItemEffectType.HP_POTION));

        assertThatThrownBy(() -> new ShopItemEffects(duplicated))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HP_POTION");
    }

    @Test
    void onlyTheSingleRepairEffectRecordsTheRequestedTarget() {
        assertThat(effectOf(ShopItemEffectType.HP_POTION).recordedTarget(LobbyRepairTarget.LAMP)).isNull();
        assertThat(new SingleRepairEffect(null, null).recordedTarget(LobbyRepairTarget.LAMP))
                .isEqualTo(LobbyRepairTarget.LAMP);
    }
}
