package com.layerstudio.backend.operationalreport.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.operationalreport.dto.CreateOperationalReportRequest;
import com.layerstudio.backend.operationalreport.dto.CreateOperationalReportResponse;
import com.layerstudio.backend.operationalreport.dto.MyOperationalReportListResponse;
import com.layerstudio.backend.operationalreport.service.OperationalReportService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/operational-reports")
public class OperationalReportController {

    private final OperationalReportService operationalReportService;

    public OperationalReportController(OperationalReportService operationalReportService) {
        this.operationalReportService = operationalReportService;
    }

    @GetMapping
    public ApiResponse<MyOperationalReportListResponse> getMyList(
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(operationalReportService.getMyList(authenticatedUser));
    }

    @PostMapping
    public ApiResponse<CreateOperationalReportResponse> create(
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser,
            @Valid @RequestBody CreateOperationalReportRequest request
    ) {
        return ApiResponse.from(operationalReportService.create(authenticatedUser, request));
    }
}
