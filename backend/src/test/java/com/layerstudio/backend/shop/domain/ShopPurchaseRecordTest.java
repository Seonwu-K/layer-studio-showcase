package com.layerstudio.backend.shop.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import org.junit.jupiter.api.Test;

/** 불변식 SHOP-002: 같은 멱등 키에 다른 내용의 요청이 오면 재시도로 보지 않는다. */
class ShopPurchaseRecordTest {

    private static ShopPurchaseRecord rememberedRequest(Long itemId, LobbyRepairTarget target) {
        ShopPurchaseRecord record = new ShopPurchaseRecord(
                null, "아이템", 10, ShopItemEffectType.SINGLE_REPAIR, target);
        record.rememberRequest("key", itemId, target, "{}");
        return record;
    }

    @Test
    void sameItemAndTargetIsARetryOfTheSameRequest() {
        assertThat(rememberedRequest(1L, LobbyRepairTarget.LAMP).matchesRequest(1L, LobbyRepairTarget.LAMP)).isTrue();
        assertThat(rememberedRequest(1L, null).matchesRequest(1L, null)).isTrue();
    }

    @Test
    void differentItemIsNotTheSameRequest() {
        assertThat(rememberedRequest(1L, LobbyRepairTarget.LAMP).matchesRequest(2L, LobbyRepairTarget.LAMP)).isFalse();
    }

    @Test
    void differentTargetIsNotTheSameRequest() {
        assertThat(rememberedRequest(1L, LobbyRepairTarget.LAMP).matchesRequest(1L, LobbyRepairTarget.STATUE))
                .isFalse();
        assertThat(rememberedRequest(1L, LobbyRepairTarget.LAMP).matchesRequest(1L, null)).isFalse();
    }
}
