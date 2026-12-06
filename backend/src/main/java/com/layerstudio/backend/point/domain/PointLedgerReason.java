package com.layerstudio.backend.point.domain;

/**
 * 포인트가 움직인 이유. 값은 DB에 문자열로 저장되므로 이름을 바꾸면 마이그레이션이 필요하다.
 */
public enum PointLedgerReason {
    /** 제출 승인 보상 지급. 참조: 승인된 제출 */
    QUEST_REWARD,
    /** 승인된 퀘스트 재제출 시 이전 보상 회수. 참조: 보상을 회수당한 제출 */
    REWARD_CLAWBACK,
    /** 상점 구매 차감. 참조: 구매 기록 */
    SHOP_PURCHASE,
    /** 원장 도입 전 이력으로 설명되지 않는 잔액. 백필에서만 쓴다 */
    OPENING_BALANCE,
    /** 사람이 결정한 정정. 원장 행은 고치지 않고 반대 부호 행을 추가한다 */
    ADJUSTMENT
}
