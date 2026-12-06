package com.layerstudio.backend.shop.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.shop.dto.PurchaseShopItemRequest;
import com.layerstudio.backend.shop.dto.PurchaseShopItemResponse;
import com.layerstudio.backend.shop.dto.ShopItemListResponse;
import com.layerstudio.backend.shop.service.ShopService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shop/items")
public class ShopController {

    private final ShopService shopService;

    public ShopController(ShopService shopService) {
        this.shopService = shopService;
    }

    @GetMapping
    public ApiResponse<ShopItemListResponse> getItems() {
        return ApiResponse.from(shopService.getItems());
    }

    @PostMapping("/{itemId}/purchase")
    public ApiResponse<PurchaseShopItemResponse> purchase(
            @PathVariable Long itemId,
            @RequestBody(required = false) PurchaseShopItemRequest request,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        PurchaseShopItemRequest safeRequest = request == null ? new PurchaseShopItemRequest(null) : request;
        return ApiResponse.from(shopService.purchase(itemId, safeRequest, authenticatedUser, idempotencyKey));
    }
}
