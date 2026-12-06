package com.layerstudio.backend.like.controller;

import com.layerstudio.backend.auth.session.AuthenticatedUser;
import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.global.error.BusinessException;
import com.layerstudio.backend.global.error.ErrorCode;
import com.layerstudio.backend.like.domain.LikeTargetType;
import com.layerstudio.backend.like.dto.LikeStatusResponse;
import com.layerstudio.backend.like.dto.SetLikeRequest;
import com.layerstudio.backend.like.service.LikeService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/archives/{archiveId}/like")
public class ArchiveLikeController {

    private final LikeService likeService;

    public ArchiveLikeController(LikeService likeService) {
        this.likeService = likeService;
    }

    @GetMapping
    public ApiResponse<LikeStatusResponse> getStatus(
            @PathVariable Long archiveId,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        return ApiResponse.from(likeService.getStatus(LikeTargetType.ARCHIVE, archiveId, authenticatedUser));
    }

    @PutMapping
    public ApiResponse<LikeStatusResponse> setLiked(
            @PathVariable Long archiveId,
            @Valid @RequestBody SetLikeRequest request,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser
    ) {
        if (authenticatedUser == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return ApiResponse.from(
                likeService.setLiked(LikeTargetType.ARCHIVE, archiveId, request.liked(), authenticatedUser));
    }
}
