package com.layerstudio.backend.shop.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 상점에서 파는 아이템. 어떤 효과(effectType)를 가지는지는 코드가 시드(ShopItemSeedRunner)로
 * 등록하고 바꿀 수 없다 — 효과 구현 자체가 코드 변경을 요구하기 때문이다. 관리자는 이미 등록된
 * 아이템의 이름/설명/이미지/가격/노출 여부만 조정한다({@link #applyAdminEditableFields}).
 */
@Entity
@Table(name = "shop_items")
public class ShopItem extends BaseTimeEntity {

    private static final int MIN_RECOVERY = 1;
    private static final int MAX_RECOVERY = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 시드 idempotency 판정용 안정적인 식별자. 화면에는 노출하지 않는다.
    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "price", nullable = false)
    private int price;

    @Enumerated(EnumType.STRING)
    @Column(name = "effect_type", nullable = false, length = 30)
    private ShopItemEffectType effectType;

    // HP_POTION일 때만 의미 있음(회복량). SINGLE_REPAIR/FULL_REPAIR는 null.
    @Column(name = "effect_value")
    private Integer effectValue;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    protected ShopItem() {
    }

    public ShopItem(
            String code,
            String name,
            String description,
            String imageUrl,
            int price,
            ShopItemEffectType effectType,
            Integer effectValue,
            boolean isActive
    ) {
        if (price < 0) {
            throw new IllegalArgumentException("가격은 0 이상이어야 한다.");
        }
        validateEffectValue(effectType, effectValue);

        this.code = code;
        this.name = name;
        this.description = description;
        this.imageUrl = imageUrl;
        this.price = price;
        this.effectType = effectType;
        this.effectValue = effectValue;
        this.isActive = isActive;
    }

    // 회복량은 회복 아이템만, 정해진 범위 안에서 가진다. 다른 효과에 값이 붙어 있으면 의미 없는
    // 데이터가 이력과 화면에 섞인다.
    private static void validateEffectValue(ShopItemEffectType effectType, Integer effectValue) {
        if (effectType != ShopItemEffectType.HP_POTION) {
            if (effectValue != null) {
                throw new IllegalArgumentException("회복 아이템만 회복량을 가진다.");
            }
            return;
        }
        if (effectValue == null || effectValue < MIN_RECOVERY || effectValue > MAX_RECOVERY) {
            throw new IllegalArgumentException("회복량은 1 이상 100 이하여야 한다.");
        }
    }

    public void applyAdminEditableFields(String name, String description, String imageUrl, int price, boolean isActive) {
        if (price < 0) {
            throw new IllegalArgumentException("가격은 0 이상이어야 한다.");
        }

        this.name = name;
        this.description = description;
        this.imageUrl = imageUrl;
        this.price = price;
        this.isActive = isActive;
    }

    /**
     * 회복 아이템의 회복량을 바꾼다. 요청 검증은 서비스가 먼저 하고, 여기서는 다른 경로로 잘못된 값이
     * 들어와 HP 계산이 어긋나는 일을 막는다.
     */
    public void changeEffectValue(int effectValue) {
        if (effectType != ShopItemEffectType.HP_POTION) {
            throw new IllegalStateException("회복 아이템만 회복량을 가진다.");
        }
        if (effectValue < MIN_RECOVERY || effectValue > MAX_RECOVERY) {
            throw new IllegalArgumentException("회복량은 1 이상 100 이하여야 한다.");
        }
        this.effectValue = effectValue;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public int getPrice() {
        return price;
    }

    public ShopItemEffectType getEffectType() {
        return effectType;
    }

    public Integer getEffectValue() {
        return effectValue;
    }

    public boolean isActive() {
        return isActive;
    }
}
