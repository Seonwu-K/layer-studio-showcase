package com.layerstudio.backend.point.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.point.dto.MonthlyPointSummaryResponse;
import com.layerstudio.backend.point.dto.PointHistoryPageResponse;
import com.layerstudio.backend.point.service.PointQueryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/points")
public class MyPointController {
    private final PointQueryService service;

    public MyPointController(PointQueryService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public ApiResponse<MonthlyPointSummaryResponse> summary(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) String month) {
        return ApiResponse.from(service.summary(user.id(), month));
    }

    @GetMapping("/history")
    public ApiResponse<PointHistoryPageResponse> history(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.from(service.history(user.id(), page, size));
    }
}
