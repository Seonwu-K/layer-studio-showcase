package com.layerstudio.backend.shop.domain;

import com.layerstudio.backend.global.common.BaseTimeEntity;
import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;

/**
 * 유저가 상점에서 무엇을 얼마에 샀는지 남기는 구매 이력. 아이템 이름/가격은 구매 시점 값을
 * 스냅샷으로 저장한다 — 이후 관리자가 아이템 이름/가격을 바꿔도 지난 이력은 그대로 유지된다.
 */
@Entity
@Table(name = "shop_purchase_records", uniqueConstraints = @UniqueConstraint(
        name = "uq_shop_purchase_user_idempotency", columnNames = {"user_id", "idempotency_key"}))
public class ShopPurchaseRecord extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "item_name", nullable = false, length = 100)
    private String itemName;

    @Column(name = "price_paid", nullable = false)
    private int pricePaid;

    @Enumerated(EnumType.STRING)
    @Column(name = "effect_type", nullable = false, length = 30)
    private ShopItemEffectType effectType;

    // SINGLE_REPAIR 구매에서만 채워진다. 그 외 효과에는 null.
    @Enumerated(EnumType.STRING)
    @Column(name = "repair_target", length = 30)
    private LobbyRepairTarget repairTarget;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "request_item_id")
    private Long requestItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_target", length = 30)
    private LobbyRepairTarget requestTarget;

    @Column(name = "response_json", columnDefinition = "TEXT")
    private String responseJson;

    public void rememberRequest(String key, Long itemId, LobbyRepairTarget target, String response) {
        this.idempotencyKey = key;
        this.requestItemId = itemId;
        this.requestTarget = target;
        this.responseJson = response;
    }

    /**
     * 같은 멱등 키로 다시 들어온 요청이 처음 요청과 같은 내용인지. 다르면 키를 잘못 재사용한 것이다.
     */
    public boolean matchesRequest(Long itemId, LobbyRepairTarget target) {
        return Objects.equals(requestItemId, itemId) && requestTarget == target;
    }

    public Long getRequestItemId() {
        return requestItemId;
    }

    public LobbyRepairTarget getRequestTarget() {
        return requestTarget;
    }

    public String getResponseJson() {
        return responseJson;
    }

    protected ShopPurchaseRecord() {
    }

    public ShopPurchaseRecord(
            User user,
            String itemName,
            int pricePaid,
            ShopItemEffectType effectType,
            LobbyRepairTarget repairTarget
    ) {
        this.user = user;
        this.itemName = itemName;
        this.pricePaid = pricePaid;
        this.effectType = effectType;
        this.repairTarget = repairTarget;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getItemName() {
        return itemName;
    }

    public int getPricePaid() {
        return pricePaid;
    }

    public ShopItemEffectType getEffectType() {
        return effectType;
    }

    public LobbyRepairTarget getRepairTarget() {
        return repairTarget;
    }
}
