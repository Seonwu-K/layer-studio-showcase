package com.layerstudio.backend.submission.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.submission.dto.CreateSubmissionRequest;
import com.layerstudio.backend.submission.dto.CreateSubmissionResponse;
import com.layerstudio.backend.submission.dto.SubmissionDetailResponse;
import com.layerstudio.backend.submission.dto.SubmissionHistoryResponse;
import com.layerstudio.backend.submission.service.SubmissionService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class SubmissionController {

    private final SubmissionService submissionService;

    public SubmissionController(SubmissionService submissionService) {
        this.submissionService = submissionService;
    }

    @PostMapping("/me/user-quests/{userQuestId}/submissions")
    public ApiResponse<CreateSubmissionResponse> create(
            @PathVariable Long userQuestId,
            @Valid @RequestBody CreateSubmissionRequest request,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(submissionService.create(userQuestId, request, authenticatedUser));
    }

    @GetMapping("/me/user-quests/{userQuestId}/submissions")
    public ApiResponse<SubmissionHistoryResponse> getHistory(
            @PathVariable Long userQuestId,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(submissionService.getHistory(userQuestId, authenticatedUser));
    }

    @GetMapping("/me/submissions/{submissionId}")
    public ApiResponse<SubmissionDetailResponse> getDetail(
            @PathVariable Long submissionId,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(submissionService.getDetail(submissionId, authenticatedUser));
    }
}
