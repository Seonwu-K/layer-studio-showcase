package com.layerstudio.backend.shop.service;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.lobby.domain.LobbyRepairTarget;
import com.layerstudio.backend.lobby.service.LobbySceneStateService;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopPurchaseRecord;
import com.layerstudio.backend.shop.dto.PurchaseShopItemRequest;
import com.layerstudio.backend.shop.dto.PurchaseShopItemResponse;
import com.layerstudio.backend.shop.dto.ShopItemListResponse;
import com.layerstudio.backend.shop.dto.ShopPurchaseHistoryResponse;
import com.layerstudio.backend.shop.repository.ShopItemRepository;
import com.layerstudio.backend.shop.service.effect.ShopItemEffect;
import com.layerstudio.backend.shop.service.effect.ShopItemEffects;
import com.layerstudio.backend.shop.repository.ShopPurchaseRecordRepository;
import com.layerstudio.backend.point.service.PointLedgerService;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import com.layerstudio.backend.userquest.service.NpcHpPenaltyService;
import java.time.LocalDateTime;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ShopService {

    private final ShopItemRepository shopItemRepository;
    private final UserRepository userRepository;
    private final LobbySceneStateService lobbySceneStateService;
    private final ShopPurchaseRecordRepository shopPurchaseRecordRepository;
    private final NpcHpPenaltyService npcHpPenaltyService;
    private final PointLedgerService pointLedgerService;
    private final ShopItemEffects shopItemEffects;
    private final ObjectMapper objectMapper;

    public ShopService(
            ShopItemRepository shopItemRepository,
            UserRepository userRepository,
            LobbySceneStateService lobbySceneStateService,
            ShopPurchaseRecordRepository shopPurchaseRecordRepository,
            NpcHpPenaltyService npcHpPenaltyService,
            PointLedgerService pointLedgerService,
            ShopItemEffects shopItemEffects,
            ObjectMapper objectMapper
    ) {
        this.shopItemRepository = shopItemRepository;
        this.userRepository = userRepository;
        this.lobbySceneStateService = lobbySceneStateService;
        this.shopPurchaseRecordRepository = shopPurchaseRecordRepository;
        this.npcHpPenaltyService = npcHpPenaltyService;
        this.pointLedgerService = pointLedgerService;
        this.shopItemEffects = shopItemEffects;
        this.objectMapper = objectMapper;
    }

    public ShopItemListResponse getItems() {
        return ShopItemListResponse.from(shopItemRepository.findByIsActiveTrue());
    }

    public ShopPurchaseHistoryResponse getHistory(AuthenticatedUser authenticatedUser) {
        return ShopPurchaseHistoryResponse.from(
                shopPurchaseRecordRepository.findByUserIdOrderByCreatedAtDesc(authenticatedUser.id()));
    }

    public ShopPurchaseHistoryResponse getHistoryForAdmin(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        return ShopPurchaseHistoryResponse.from(shopPurchaseRecordRepository.findByUserIdOrderByCreatedAtDesc(userId));
    }

    @Transactional
    public PurchaseShopItemResponse purchase(
            Long itemId,
            PurchaseShopItemRequest request,
            AuthenticatedUser authenticatedUser,
            String idempotencyKey
    ) {
        if (idempotencyKey != null && !idempotencyKey.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
        }

        // 키 확인과 효과·차감·응답 저장을 같은 사용자 행 락/트랜잭션 안에서 처리한다.
        User user = userRepository.findByIdForUpdate(authenticatedUser.id())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (idempotencyKey != null) {
            ShopPurchaseRecord previous = shopPurchaseRecordRepository
                    .findByUserIdAndIdempotencyKey(user.getId(), idempotencyKey).orElse(null);
            if (previous != null) {
                if (!previous.matchesRequest(itemId, request.target())) {
                    throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_CONFLICT);
                }
                try {
                    return objectMapper.readValue(previous.getResponseJson(), PurchaseShopItemResponse.class);
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException("Stored purchase response could not be read.", exception);
                }
            }
        }

        // 재시도는 변경된 가격·비활성 상태·잔액·지연 페널티보다 먼저 최초 응답을 반환한다.
        ShopItem item = shopItemRepository.findById(itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SHOP_ITEM_NOT_FOUND));
        if (!item.isActive()) {
            throw new BusinessException(ErrorCode.SHOP_ITEM_INACTIVE);
        }

        // HP 회복 아이템은 밀린 페널티가 아직 반영 안 된 상태에서 먼저 적용되면(예: HP 90에서
        // +20을 사면 100으로 상한된 뒤 뒤늦게 -5가 적용돼 95) 시간 순서상 원래 받아야 할 회복량보다
        // 적게 받는다. 효과 적용 전에 지연 계산된 페널티부터 확정한다.
        npcHpPenaltyService.applyOverduePenalties(user);

        // 장기 방치 리셋이 아직 반영 안 된 상태(marker가 살아있음)에서 수리를 먼저 구매하면, 이후
        // 조회 시점에 리셋이 뒤늦게 적용되며 방금 구매한 수리 기록까지 함께 삭제될 수 있다.
        // 수리 효과 적용 전에 밀린 리셋부터 확정해 이 구매가 리셋 대상에 섞이지 않게 한다.
        lobbySceneStateService.applyLongNeglectResetIfNeeded(user);

        if (!user.canAfford(item.getPrice())) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_POINT);
        }

        // 어떤 효과인지는 여기서 묻지 않는다. 효과 종류별 구현이 적용 가능 여부까지 스스로 판단한다.
        ShopItemEffect effect = shopItemEffects.of(item.getEffectType());
        Set<LobbyRepairTarget> repairedTargets = effect.apply(user, item, request.target());

        LobbyRepairTarget appliedTarget = effect.recordedTarget(request.target());
        ShopPurchaseRecord purchaseRecord =
                new ShopPurchaseRecord(user, item.getName(), item.getPrice(), item.getEffectType(), appliedTarget);
        shopPurchaseRecordRepository.save(purchaseRecord);
        // 원장 행이 구매 기록을 참조하므로 구매 기록을 먼저 저장해 id를 얻는다(IDENTITY라 save 시점에 insert).
        pointLedgerService.chargeShopPurchase(user, purchaseRecord.getId(), item.getPrice(), LocalDateTime.now());

        PurchaseShopItemResponse response =
                new PurchaseShopItemResponse(item.getId(), user.getPoint(), user.getSyncRate(), repairedTargets);
        if (idempotencyKey != null) {
            try {
                purchaseRecord.rememberRequest(idempotencyKey, itemId, request.target(),
                        objectMapper.writeValueAsString(response));
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Purchase response could not be stored.", exception);
            }
        }
        return response;
    }
}
