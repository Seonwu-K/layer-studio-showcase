package com.layerstudio.backend.submission.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.submission.dto.AdminSubmissionListResponse;
import com.layerstudio.backend.submission.dto.ReviewSubmissionRequest;
import com.layerstudio.backend.submission.dto.ReviewSubmissionResponse;
import com.layerstudio.backend.submission.dto.SubmissionDetailResponse;
import com.layerstudio.backend.submission.service.AdminSubmissionReviewService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/submissions")
public class AdminSubmissionController {

    private final AdminSubmissionReviewService adminSubmissionReviewService;

    public AdminSubmissionController(AdminSubmissionReviewService adminSubmissionReviewService) {
        this.adminSubmissionReviewService = adminSubmissionReviewService;
    }

    @GetMapping
    public ApiResponse<AdminSubmissionListResponse> getList() {
        return ApiResponse.from(adminSubmissionReviewService.getList());
    }

    @PostMapping("/{submissionId}/review")
    public ApiResponse<ReviewSubmissionResponse> review(
            @PathVariable Long submissionId,
            @Valid @RequestBody ReviewSubmissionRequest request,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(
                adminSubmissionReviewService.review(submissionId, request, authenticatedUser)
        );
    }

    @GetMapping("/{submissionId}")
    public ApiResponse<SubmissionDetailResponse> getDetail(@PathVariable Long submissionId) {
        return ApiResponse.from(adminSubmissionReviewService.getDetail(submissionId));
    }
}
