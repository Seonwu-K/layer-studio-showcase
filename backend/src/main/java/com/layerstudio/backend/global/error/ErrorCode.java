package com.layerstudio.backend.global.error;

import org.springframework.http.HttpStatus;

/**
 * 상태 코드 기준: 요청 자체가 계약에 맞지 않으면(형식, 필수 값, 값의 범위) 400, 요청은 유효하지만
 * 리소스의 현재 상태와 충돌하면(이미 검수됨, 잔액 부족, 비활성, 중복, 사용 중) 409를 쓴다.
 * 같은 요청을 고쳐 보내야 하는지(400), 상태가 바뀐 뒤 다시 시도할 수 있는지(409)를 구분해 준다.
 */
public enum ErrorCode {
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "Request value is invalid."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have permission."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Requested resource was not found."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Request method is not supported."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content type is not supported."),
    DUPLICATED_EMAIL(HttpStatus.CONFLICT, "Email is already in use."),
    DUPLICATED_NICKNAME(HttpStatus.CONFLICT, "Nickname is already in use."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email or password is invalid."),
    ACCOUNT_PENDING_APPROVAL(HttpStatus.FORBIDDEN, "Account is pending approval."),
    ACCOUNT_REJECTED(HttpStatus.FORBIDDEN, "Account approval was rejected."),
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "Account is suspended."),
    ADMIN_SELF_DEACTIVATION_NOT_ALLOWED(HttpStatus.CONFLICT, "Admin cannot deactivate their own account."),
    LAST_ADMIN_DEACTIVATION_NOT_ALLOWED(HttpStatus.CONFLICT, "The last approved admin cannot be deactivated."),
    DISCORD_OAUTH_STATE_MISMATCH(HttpStatus.BAD_REQUEST, "Discord OAuth state does not match."),
    DISCORD_OAUTH_FAILED(HttpStatus.UNAUTHORIZED, "Discord OAuth authentication failed."),
    DISCORD_GUILD_MEMBERSHIP_REQUIRED(HttpStatus.FORBIDDEN, "You must be a member of the required Discord server."),
    DISCORD_SIGNUP_NOT_VERIFIED(HttpStatus.UNAUTHORIZED, "Discord verification is required before completing signup."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "User was not found."),
    QUEST_TEMPLATE_NOT_FOUND(HttpStatus.NOT_FOUND, "Quest template was not found."),
    QUEST_TEMPLATE_INACTIVE(HttpStatus.CONFLICT, "Quest template is inactive."),
    QUEST_CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Quest category was not found."),
    DUPLICATED_QUEST_CATEGORY(HttpStatus.CONFLICT, "Quest category code is already in use."),
    QUEST_CATEGORY_IN_USE(HttpStatus.CONFLICT, "Quest category is in use."),
    USER_QUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "User quest was not found."),
    SUBMISSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Submission was not found."),
    ARCHIVE_NOT_FOUND(HttpStatus.NOT_FOUND, "Archive was not found."),
    OPERATIONAL_REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "Operational report was not found."),
    MINIGAME_SCRATCH_DAILY_LIMIT_REACHED(HttpStatus.CONFLICT, "Today's scratch cards are used up."),
    MINIGAME_SCRATCH_CARD_NOT_FOUND(HttpStatus.CONFLICT, "There is no scratch card to reveal."),
    CHARACTER_DIALOGUE_NOT_FOUND(HttpStatus.NOT_FOUND, "Character dialogue was not found."),
    DIALOGUE_CHARACTER_NOT_FOUND(HttpStatus.NOT_FOUND, "Dialogue character was not found."),
    DUPLICATED_DIALOGUE_CHARACTER(HttpStatus.CONFLICT, "Dialogue character code is already in use."),
    DIALOGUE_CHARACTER_IN_USE(HttpStatus.CONFLICT, "Dialogue character is in use."),
    DIALOGUE_CONTEXT_NOT_FOUND(HttpStatus.NOT_FOUND, "Dialogue context was not found."),
    DUPLICATED_DIALOGUE_CONTEXT(HttpStatus.CONFLICT, "Dialogue context code is already in use."),
    DIALOGUE_CONTEXT_IN_USE(HttpStatus.CONFLICT, "Dialogue context is in use."),
    SUBMISSION_REVIEW_NOT_ALLOWED(HttpStatus.CONFLICT, "Submission review is not allowed."),
    COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Comment was not found."),
    COMMENT_NOT_OWNED(HttpStatus.FORBIDDEN, "You do not own this comment."),
    COMMENT_DEPTH_EXCEEDED(HttpStatus.BAD_REQUEST, "Comment replies cannot be nested deeper than 1 level."),
    COMMENT_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "Target post for the comment was not found."),
    COMMENT_TARGET_MISMATCH(HttpStatus.BAD_REQUEST, "Parent comment does not belong to the same target."),
    USER_QUEST_NOT_SUBMITTABLE(HttpStatus.CONFLICT, "This user quest is not in a submittable state."),
    MINIMUM_IMAGE_REQUIRED(HttpStatus.BAD_REQUEST, "At least one image is required."),
    DUE_AT_MUST_BE_FUTURE(HttpStatus.BAD_REQUEST, "Due date must be in the future."),
    FILE_UPLOAD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "File upload failed."),
    IDEMPOTENCY_KEY_INVALID(HttpStatus.BAD_REQUEST, "Idempotency-Key must be 1-128 ASCII letters, digits, or ._:-."),
    IDEMPOTENCY_KEY_CONFLICT(HttpStatus.CONFLICT, "Idempotency-Key was already used for another purchase."),
    SHOP_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "Shop item was not found."),
    SHOP_ITEM_INACTIVE(HttpStatus.CONFLICT, "Shop item is not currently available."),
    INSUFFICIENT_POINT(HttpStatus.CONFLICT, "You do not have enough points."),
    SHOP_REPAIR_TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "A repair target is required for this item."),
    SHOP_REPAIR_TARGET_ALREADY_REPAIRED(HttpStatus.CONFLICT, "The selected target is already repaired."),
    SHOP_NOTHING_TO_REPAIR(HttpStatus.CONFLICT, "There is nothing left to repair."),
    SHOP_SYNC_RATE_ALREADY_FULL(HttpStatus.CONFLICT, "Sync rate is already at maximum."),
    SUBMISSION_REWARD_CLAWBACK_INSUFFICIENT_BALANCE(
            HttpStatus.CONFLICT, "Previous reward cannot be fully reclaimed with the current balance."),
    LIKE_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "Target post for the like was not found."),
    GALLERY_CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Gallery category was not found."),
    DUPLICATED_GALLERY_CATEGORY(HttpStatus.CONFLICT, "Gallery category code is already in use."),
    GALLERY_CATEGORY_IN_USE(HttpStatus.CONFLICT, "Gallery category is in use."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error occurred."),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "A required dependency is unavailable.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
