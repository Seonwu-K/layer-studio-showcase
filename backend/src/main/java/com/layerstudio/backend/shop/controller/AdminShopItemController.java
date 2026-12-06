package com.layerstudio.backend.shop.controller;

import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.shop.dto.ShopItemListResponse;
import com.layerstudio.backend.shop.dto.ShopItemResponse;
import com.layerstudio.backend.shop.dto.UpdateShopItemRequest;
import com.layerstudio.backend.shop.service.AdminShopItemService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/shop-items")
public class AdminShopItemController {

    private final AdminShopItemService adminShopItemService;

    public AdminShopItemController(AdminShopItemService adminShopItemService) {
        this.adminShopItemService = adminShopItemService;
    }

    @GetMapping
    public ApiResponse<ShopItemListResponse> getItems() {
        return ApiResponse.from(adminShopItemService.getItems());
    }

    // 보내지 않은 회복량은 기존 값을 유지하는 부분 수정이므로 PATCH가 맞다. PUT은 프론트와 백엔드가
    // 따로 배포되는 동안 이전 클라이언트가 깨지지 않도록 남겨둔 호환 경로다.
    @RequestMapping(path = "/{itemId}", method = {RequestMethod.PATCH, RequestMethod.PUT})
    public ApiResponse<ShopItemResponse> update(
            @PathVariable Long itemId,
            @Valid @RequestBody UpdateShopItemRequest request
    ) {
        return ApiResponse.from(adminShopItemService.update(itemId, request));
    }
}
