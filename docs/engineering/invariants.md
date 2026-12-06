# 불변식

어떤 순서로, 몇 번, 동시에 요청이 오더라도 깨지면 안 되는 규칙입니다. 구현·테스트·리뷰가 같은 ID를 기준으로 삼습니다.

- 구현: 불변식을 지키는 지점(도메인 메서드, 행 잠금, DB 제약)을 아래 표에서 찾습니다.
- 테스트: 불변식을 검증하는 테스트의 Javadoc에 ID를 적습니다.
- 리뷰: 불변식을 깨뜨리는 finding에는 ID를 함께 적습니다(`docs/review/review-policy.md`).

불변식을 추가·변경하면 이 표, 지키는 코드, 검증 테스트를 한 PR에서 함께 바꿉니다. "검증"이 비어 있는 불변식은
지켜진다고 말하지 않습니다. 결함을 넣었을 때 표의 테스트가 실제로 실패하는지는
[테스트 유효성](test-effectiveness.md)에서 확인합니다.

## 포인트

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `POINT-001` | 잔액은 어떤 동시 요청에서도 음수가 되지 않는다 | `User.changePoint`가 음수 결과를 거부, 잔액 변경 전 `findByIdForUpdate`로 사용자 행 잠금 | `ShopIdempotencyPostgresTest.concurrentPurchasesWithDifferentKeysNeverSpendMoreThanTheBalance` |
| `POINT-002` | 사용자마다 `SUM(point_ledger.delta) = users.point`다. 잔액이 바뀌면 원장 행이 반드시 함께 남는다 | `PointLedgerService.record`가 잔액 변경과 원장 기록을 한 메서드에서 수행 | `PointLedgerFlowIntegrationTest.everyPointChangeIsRecordedInLedger`, `rejectedPurchaseLeavesNoLedgerEntry` |
| `POINT-003` | 같은 사유·같은 대상의 포인트 이동은 한 번만 기록된다 | `uk_point_ledger_reason_ref (reason, ref_type, ref_id)` | `ConcurrentSubmissionReviewPostgresTest.concurrentApprovalsOfTheSameSubmissionGrantTheRewardOnce` |
| `TX-001` | 잔액은 `PointLedgerService`를 통해서만, 호출자가 연 트랜잭션 안에서만 바뀐다 | `Propagation.MANDATORY`, ArchUnit 규칙 | `ArchitectureRulesTest.onlyPointLedgerServiceChangesPointBalance` |

## 상점

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `SHOP-001` | 같은 사용자의 같은 `Idempotency-Key`는 몇 번, 동시에 보내도 한 번만 차감하고 같은 응답을 돌려준다 | `uq_shop_purchase_user_idempotency (user_id, idempotency_key)`, 사용자 행 잠금 뒤 기존 기록 조회 | `ShopIdempotencyPostgresTest.twentyConcurrentRequestsWithSameKeyReturnSameResponseAndChargeOnce`, `databaseRejectsDuplicateUserKeyEvenOutsideTheService` |
| `SHOP-002` | 같은 키로 다른 내용(아이템·대상)을 보내면 처음 결과를 돌려주지 않고 거부한다 | `ShopPurchaseRecord.matchesRequest` | `ShopPurchaseRecordTest`, `ShopIdempotencyPostgresTest.replaySurvivesChangedItemAndLaterPurchasesButRejectsChangedPayload` |

## 과제·제출·보상

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `QUEST-001` | 과제 상태는 항상 가장 최근 제출의 상태와 짝이 맞고, `PENDING`인 제출은 최신 회차 하나뿐이다 | `Submission.submit`·`review`가 `UserQuest` 상태를 함께 바꿈(`ReviewDecision`이 두 상태를 짝지음), 제출 시 과제 행 잠금 | `SubmissionLifecycleProperties`, `ConcurrentSubmissionReviewPostgresTest.concurrentSubmissionsToTheSameQuestCreateOneRound` |
| `QUEST-002` | 재제출하면 이전 승인의 보상을 전액 회수한다. 전액 회수할 수 없으면 재제출을 거부하고 아무것도 바꾸지 않는다 | `SubmissionService`가 `User.canPayBack` 확인 뒤 회수 | `SubmissionFlowIntegrationTest.resubmittingAfterPartialSpendIsRejectedWhenBalanceCannotCoverFullClawback`, `SubmissionLifecycleProperties` |
| `REWARD-001` | 감액된 보상은 0 이상이고 원래 보상을 넘지 않는다 | `QuestReward.reducedBy` | `LatePenaltyProperties.reducedRewardIsNeverNegativeAndNeverExceedsTheOriginal`, `QuestRewardTest` |
| `REWARD-002` | 마감 이전 제출은 감액이 없고, 늦을수록 보상이 늘어나지 않는다 | `LatePenalty.of`·`applyTo` | `LatePenaltyProperties`, `LatePenaltyTest` |
| `REWARD-003` | 한 제출은 한 번만 검수되고 보상도 한 번만 지급된다. 사용자가 보유한 과제 보상은 최신 승인분과 같다 | `Submission.review`가 `PENDING`이 아니면 거부, 검수 시 사용자·제출 행 잠금 | `ConcurrentSubmissionReviewPostgresTest`, `AdminSubmissionManagementIntegrationTest`, `SubmissionLifecycleProperties` |

## 권한

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `AUTH-001` | 학생은 자신의 과제·제출만 조회하고 제출한다 | `UserQuest.requireOwnedBy`·`requireSubmittableBy`, `Submission.requireSubmittedBy` | `SubmissionOwnershipIntegrationTest`, `SubmissionTest.onlyTheSubmitterPassesTheOwnershipCheck` |

## 아직 불변식으로 올리지 않은 규칙

좋아요 중복 방지(`uk_likes_user_target`), 파일 업로드 소유, 로비 복구 상태는 제약과 테스트가 있지만 ID를 붙이지 않았습니다.
해당 영역을 바꾸는 PR에서 ID를 부여합니다.
