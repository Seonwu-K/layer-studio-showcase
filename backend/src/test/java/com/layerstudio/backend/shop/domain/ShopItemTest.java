package com.layerstudio.backend.shop.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShopItemTest {

    private static ShopItem item(int price, ShopItemEffectType effectType, Integer effectValue) {
        return new ShopItem("CODE", "이름", "설명", null, price, effectType, effectValue, true);
    }

    @Test
    void freeItemsAreAllowedButNegativePricesAreNot() {
        assertThatCode(() -> item(0, ShopItemEffectType.FULL_REPAIR, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> item(-1, ShopItemEffectType.FULL_REPAIR, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void recoveryItemAcceptsAmountsWithinRange(int amount) {
        assertThatCode(() -> item(30, ShopItemEffectType.HP_POTION, amount)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    void recoveryItemRejectsAmountsOutOfRange(int amount) {
        assertThatThrownBy(() -> item(30, ShopItemEffectType.HP_POTION, amount))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recoveryItemNeedsAnAmount() {
        assertThatThrownBy(() -> item(30, ShopItemEffectType.HP_POTION, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void repairItemsCannotCarryARecoveryAmount() {
        assertThatThrownBy(() -> item(50, ShopItemEffectType.SINGLE_REPAIR, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void adminEditCanMakeAnItemFree() {
        ShopItem item = item(30, ShopItemEffectType.HP_POTION, 40);

        item.applyAdminEditableFields("이름", "설명", null, 0, false);

        assertThat(item.getPrice()).isZero();
        assertThat(item.isActive()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void recoveryAmountCanBeChangedWithinRange(int amount) {
        ShopItem item = item(30, ShopItemEffectType.HP_POTION, 40);

        item.changeEffectValue(amount);

        assertThat(item.getEffectValue()).isEqualTo(amount);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    void recoveryAmountCannotBeChangedOutOfRange(int amount) {
        ShopItem item = item(30, ShopItemEffectType.HP_POTION, 40);

        assertThatThrownBy(() -> item.changeEffectValue(amount)).isInstanceOf(IllegalArgumentException.class);
        assertThat(item.getEffectValue()).isEqualTo(40);
    }

    @Test
    void repairItemCannotBeGivenARecoveryAmount() {
        ShopItem item = item(50, ShopItemEffectType.FULL_REPAIR, null);

        assertThatThrownBy(() -> item.changeEffectValue(10)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void adminEditCannotSetANegativePrice() {
        ShopItem item = item(30, ShopItemEffectType.HP_POTION, 40);

        assertThatThrownBy(() -> item.applyAdminEditableFields("이름", "설명", null, -1, true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
