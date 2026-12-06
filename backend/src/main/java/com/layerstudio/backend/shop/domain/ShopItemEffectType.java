package com.layerstudio.backend.shop.domain;

/**
 * 상점 아이템 구매 시 실제로 어떤 효과가 적용되는지를 결정한다. 이 값은 코드로만 다루고
 * 관리자가 바꿀 수 없다 — 새 효과 종류가 필요하면 코드 배포가 필요하다는 뜻이다.
 * 관리자는 이 카탈로그 위에서 가격/설명/이미지/노출 여부와 회복 아이템의 회복량만 조정한다.
 */
public enum ShopItemEffectType {
    /** 비비드 HP(User.syncRate)를 effectValue만큼 회복시킨다. */
    HP_POTION,
    /** 요청에 지정된 로비 오브젝트/명암 하나만 수리한다(LobbyRepairTarget 필요). */
    SINGLE_REPAIR,
    /** 아직 수리 안 된 로비 오브젝트/명암을 전부 한 번에 수리한다. */
    FULL_REPAIR
}
