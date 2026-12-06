package com.layerstudio.backend.point.controller;

import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.point.dto.PointReconciliationResponse;
import com.layerstudio.backend.point.service.PointReconciliationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/points")
public class AdminPointController {

    private final PointReconciliationService service;

    public AdminPointController(PointReconciliationService service) {
        this.service = service;
    }

    @GetMapping("/reconciliation")
    public ApiResponse<PointReconciliationResponse> reconcile() {
        return ApiResponse.from(service.reconcile());
    }
}
