package com.layerstudio.backend.submission.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.OptBoolean;
import com.layerstudio.backend.submission.domain.ReviewDecision;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ReviewSubmissionRequest(
        @NotNull
        ReviewDecision decision,
        ReviewFeedbackRequest feedback,
        ReviewArchiveRequest archive,
        @JsonFormat(lenient = OptBoolean.FALSE)
        LocalDateTime reworkDueAt
) {
}
