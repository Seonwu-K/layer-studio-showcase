# Layer Studio — 핵심 코드와 검증 방식

그림 과제를 퀘스트처럼 수행하는 그림 교육 플랫폼 **Layer Studio**의 백엔드 핵심 코드를 발췌한 저장소입니다.
원본은 운영 중인 서비스의 비공개 저장소(Next.js + Spring Boot 모노레포)이고, 여기에는 설계 의도를 설명할 수 있는 부분만 옮겼습니다.

- 읽기 위한 발췌본입니다. 일부 파일만 있어서 **빌드되지 않습니다.** 아래 수치는 원본 저장소에서 실행한 결과입니다.
- 패키지 경로는 원본 그대로입니다. 커밋 이력, 설정, 인프라 코드, 프론트엔드, 리소스는 넣지 않았습니다.
- 스택: Java 21, Spring Boot 3.5, JPA, PostgreSQL, Flyway, JUnit 5, Testcontainers, ArchUnit, jqwik, PIT

## 이 저장소가 보여주려는 것

구현에 AI 코딩 도구를 적극적으로 썼습니다. 그래서 코드를 누가 썼는지보다 다음 세 가지를 사람이 쥐고 있는지가 중요하다고 봤습니다.

1. **기준** — 무엇이 깨지면 안 되는가를 코드보다 먼저, ID를 붙여 정의한다. → [불변식](docs/engineering/invariants.md)
2. **구조** — 그 기준이 한 곳에서만 지켜지도록 책임을 나눈다. → 2~4장
3. **증거** — 테스트가 통과한다는 사실이 아니라, **결함을 넣으면 테스트가 실패한다**는 사실로 확인한다. → [테스트 유효성](docs/engineering/test-effectiveness.md)

| 궁금한 것 | 먼저 볼 곳 |
|---|---|
| 도메인 규칙을 객체에 어떻게 담았나 | `submission/domain/Submission.java`, `LatePenalty.java`, `userquest/domain/UserQuest.java` |
| 돈처럼 다뤄야 하는 값을 어떻게 지키나 | `point/service/PointLedgerService.java`, `shop/service/ShopService.java`, ADR-011 |
| 테스트가 정말 결함을 잡는지 어떻게 아나 | `docs/engineering/test-effectiveness.md`, `backend/scripts/fault-injection.sh` |
| AI와 어떻게 일하나 | `docs/process/ai-workflow.md`, `docs/review/review-policy.md` |

## 서비스의 핵심 흐름

학생이 과제를 제출하면 관리자가 검수하고, 승인되면 보상(EXP·포인트)이 지급됩니다. 늦게 내면 보상이 줄고, 포인트는 상점에서 씁니다.

```mermaid
flowchart LR
    A[과제 할당<br/>UserQuest.assign] --> B[제출<br/>Submission.submit]
    B --> C{검수<br/>Submission.review}
    C -->|승인| D[보상 지급<br/>PointLedgerService]
    C -->|보완 요청| B
    C -->|반려| E[종료]
    D --> F[상점 구매<br/>ShopService + ShopItemEffect]
    D -->|승인 후 재제출| G[보상 회수<br/>clawBackQuestReward] --> B
```

아래 경로는 모두 `backend/src/main/java/com/layerstudio/backend/` 기준이고, 테스트는 `backend/src/test/java/com/layerstudio/backend/` 기준입니다.

---

## 1. 기준: 불변식을 먼저 정한다

포인트가 움직이는 서비스라서 "어떤 순서로, 몇 번, 동시에 요청이 와도 깨지면 안 되는 규칙"을 문서 한 곳에 ID로 정리했습니다.
구현·테스트·리뷰가 같은 ID를 씁니다. 전체 표는 [`docs/engineering/invariants.md`](docs/engineering/invariants.md)에 있습니다.

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `POINT-001` | 잔액은 동시 요청에서도 음수가 되지 않는다 | `User.changePoint` + 사용자 행 잠금 | 키가 다른 20개 동시 구매(PostgreSQL) |
| `POINT-002` | `SUM(원장 delta) = 잔액` | `PointLedgerService.record` 한 곳에서 잔액과 원장을 함께 변경 | 지급→회수→재승인→구매 매 단계 대조 |
| `POINT-003` | 같은 사유·대상의 포인트 이동은 한 번만 기록된다 | 원장 유니크 제약 `(reason, ref_type, ref_id)` | 관리자 8명 동시 승인 |
| `TX-001` | 잔액은 원장 서비스를 통해서만, 호출자의 트랜잭션 안에서만 바뀐다 | `Propagation.MANDATORY` | ArchUnit 규칙 |
| `SHOP-001` | 같은 멱등 키는 몇 번 보내도 한 번만 차감하고 같은 응답을 준다 | `(user_id, idempotency_key)` 유니크 + 행 잠금 | 같은 키 20개 동시 요청 |
| `SHOP-002` | 같은 키에 다른 내용이 오면 거부한다 | `ShopPurchaseRecord.matchesRequest` | 단위 + PostgreSQL |
| `QUEST-001` | 과제 상태는 최신 제출 상태와 항상 짝이 맞는다 | `Submission.submit`·`review`가 두 상태를 함께 변경 | 임의 순서 상태 전이 속성 테스트 |
| `QUEST-002` | 재제출 시 이전 보상을 전액 회수하고, 불가능하면 재제출을 거부한다 | `User.canPayBack` 확인 뒤 회수 | 통합 + 속성 테스트 |
| `REWARD-001`~`003` | 감액 보상은 0 이상·원래 이하, 늦을수록 늘지 않는다, 한 제출은 한 번만 보상된다 | `QuestReward`, `LatePenalty`, `Submission.review` | 속성 테스트 + 동시성 테스트 |
| `AUTH-001` | 학생은 자신의 과제·제출만 다룬다 | `UserQuest.requireOwnedBy` 등 | 다른 학생 세션으로 접근 |

"검증" 칸이 비어 있는 불변식은 지켜진다고 말하지 않는 것이 규칙입니다. 좋아요 중복·파일 소유처럼 제약과 테스트는 있지만 아직 ID를 붙이지 않은 규칙은 문서 끝에 따로 적어 두었습니다.

---

## 2. REST API 설계 기준

기준은 원본 저장소의 API 명세에 문서로 두고, 가능한 것은 테스트로 강제합니다.

| 기준 | 이유 | 코드 |
|---|---|---|
| 소비자별로 경로를 나눈다. 관리자는 `/api/admin/**`, 현재 사용자는 `/api/me/**` | `/api/me`는 다른 사용자 ID를 받지 않고 세션에서 꺼낸다. 경로만으로 권한 범위가 드러난다 | `point/controller/MyPointController`, `AdminPointController` |
| 성공은 `{data}`, 실패는 `{status, code, message}` | 프론트가 응답 형태를 한 가지로만 다룬다 | `global/api/ApiResponse`, `global/error/ErrorResponse` |
| 400은 "요청이 계약에 안 맞음", 409는 "요청은 맞지만 현재 상태와 충돌" | 클라이언트가 요청을 고쳐야 하는지, 상태가 바뀐 뒤 다시 시도할 수 있는지 구분된다 | `global/error/ErrorCode` |
| 예상 가능한 입력 오류에 500을 쓰지 않는다 | 클라이언트 잘못이 서버 장애로 보이고 운영 로그가 오염된다 | `global/error/GlobalExceptionHandler` |
| 재시도해도 안전해야 하는 쓰기는 계약에 명시한다 | 모바일 환경에서 응답 유실 후 재시도는 흔하다 | 좋아요는 토글이 아니라 최종 상태를 `PUT`으로 지정(`like/controller/ArchiveLikeController`), 구매는 `Idempotency-Key` 헤더(`shop/controller/ShopController`) |
| `PUT`은 전체 교체, `PATCH`는 부분 수정 | 메서드만 보고 보내지 않은 필드가 어떻게 되는지 알 수 있다 | `shop/controller/AdminShopItemController` |

**테스트로 강제하는 부분**

- `architecture/ArchitectureRulesTest`: 컨트롤러는 공통 envelope만 반환하고, Repository에 직접 의존하지 않으며, `@Transactional`을 쓰지 않습니다.
- `global/error/ClientErrorResponseIntegrationTest`: 없는 경로, 틀린 메서드, enum에 없는 쿼리 값, 숫자 자리의 문자, 필수 파라미터 누락이 500이 아닌지 확인합니다.

**판단이 필요했던 지점**

- `GlobalExceptionHandler`는 `IllegalArgumentException` 전체를 400으로 바꾸지 않습니다. 그렇게 하면 서버 코드의 버그까지 클라이언트 잘못으로 보입니다. 원인이 분명한 예외만 이름을 지정해 받습니다.
- 수정 메서드를 바로잡을 때 이전 메서드도 함께 받게 했습니다. 프론트와 백엔드가 따로 배포되어, 그 사이에 이전 클라이언트가 깨지기 때문입니다.
- 기준에서 벗어났지만 고치지 않은 것도 있습니다(`/api/gallery` 단수형, 동사형 `/purchase` 경로, 성공 응답이 모두 200). 소비자를 깨뜨리는 비용이 더 크다고 보고 명세에 "알려진 예외"로 적어 두었습니다.

---

## 3. 객체지향: 책임의 경계

### 객체에게 묻지 않고 시킨다 (Tell, Don't Ask)

이전에는 서비스가 `submission.getStatus()`로 상태를 꺼내 검수 가능 여부를 판단하고, 보상도 서비스의 private 메서드가 계산했습니다. 지금은 `Submission`이 스스로 처리합니다.

```java
// submission/service/AdminSubmissionReviewService
submission.review(request.decision(), request.reworkDueAt(), reviewedAt);
```

`Submission.review`가 하는 일: 검수 대기 상태인지 확인 → 지각 감액을 적용해 보상 계산 → 자기 상태 변경 → 과제(`UserQuest`)의 상태·보상·보완 마감 반영.
서비스에는 **도메인 객체가 할 수 없는 일**만 남았습니다. 잠금 순서, 피드백·아카이브 저장, 원장 기록입니다.

모든 getter를 없애지는 않았습니다. 응답 DTO로 옮기는 조회용 getter는 그대로 두고, **판단에 쓰이던 getter**만 메시지로 바꿨습니다(`userQuest.requireSubmittableBy`, `submission.requireSubmittedBy`, `user.canAfford`, `purchaseRecord.matchesRequest`).

### 생성 시점에 유효한 객체만 만든다

| 객체 | 만드는 방법 | 생성 시 보장하는 것 |
|---|---|---|
| `submission/domain/Submission` | `Submission.submit(...)` (생성자 private) | 남의 과제·검수 대기 중인 과제에는 만들 수 없다. 항상 `PENDING`으로 시작하고 지각 감액이 이 시점에 확정된다 |
| `userquest/domain/UserQuest` | `UserQuest.assign(...)` (생성자 private) | 비활성 템플릿은 할당할 수 없고 마감은 할당 시각 이후다. 항상 `ASSIGNED`로 시작한다 |
| `submission/domain/LatePenalty` | `LatePenalty.of(dueAt, submittedAt)` | 감액율은 마감과 제출 시각으로만 정해진다. 외부에서 임의의 값을 넣을 수 없다 |
| `quest/domain/QuestReward` | record | EXP·포인트는 음수가 될 수 없다 |
| `shop/domain/ShopItem` | 생성자 | 가격은 0 이상, 회복량은 회복 아이템만 1~100 |

이전에는 `new Submission(..., status, isLate, penaltyRate)`처럼 상태와 감액율을 외부에서 그대로 받았습니다. 테스트 픽스처도 임의의 상태를 주입했는데, 지금은 테스트도 제출→검수의 실제 전이를 거쳐서만 상태를 만듭니다.

### 값의 의미를 타입으로 좁힌다

`submission/domain/ReviewDecision`은 검수 결과로 올 수 있는 값을 `APPROVED`, `REWORK_REQUESTED`, `REJECTED` 셋으로 좁힙니다.
`SubmissionStatus`를 그대로 받으면 `PENDING`이 검수 결과로 들어올 수 있고, 그 경우 제출은 `PENDING`인데 과제만 `REJECTED`가 되어 어긋납니다. 계약 자체에서 그 입력이 불가능하게 했습니다.

### 변경 지점을 한 곳으로 모은다

- **포인트 잔액**: `User.changePoint`는 `point/service/PointLedgerService`만 호출할 수 있습니다. 주석이 아니라 ArchUnit 규칙(`onlyPointLedgerServiceChangesPointBalance`)이 강제합니다. 잔액과 원장 기록이 따로 놀 수 없습니다.
- **상점 효과**: 효과 종류마다 `shop/service/effect/ShopItemEffect` 구현을 하나씩 둡니다. `ShopService`는 효과 종류로 분기하지 않습니다. 새 효과는 enum 값과 구현을 추가하면 되고, 멱등 키·잠금·원장 기록이 있는 구매 흐름은 건드리지 않습니다.
  구현이 빠진 효과 종류가 있으면 `ShopItemEffects`가 **기동 시점에** 실패시킵니다. 구매 요청이 들어온 뒤에야 500으로 드러나는 것보다 낫습니다.

**판단이 필요했던 지점**

- 도메인 객체가 `BusinessException`(HTTP 상태를 가진 `ErrorCode` 포함)을 던집니다. 도메인이 표현 계층의 개념을 아는 셈이지만, 도메인 전용 예외 계층을 따로 두고 변환하는 비용보다 "규칙을 어긴 그 자리에서 무슨 규칙인지 말한다"는 이점을 택했습니다.
- 효과 전략은 지금 3종뿐입니다. 종류가 고정이라면 `switch`가 더 단순합니다. 분리한 이유는 확장 가능성보다, 구매 흐름(돈이 움직이는 코드)을 효과 추가 때마다 고치지 않기 위해서입니다.

---

## 4. 동시성과 멱등성

### 같은 일이 두 번 반영되지 않게 하는 장치

| 상황 | 장치 | 코드 |
|---|---|---|
| 같은 제출에 보상이 두 번 지급됨 | 원장의 `(reason, ref_type, ref_id)` 유니크 제약. 코드가 틀려도 DB가 막는다 | `point/domain/PointLedgerEntry` |
| 구매 요청 재시도로 두 번 차감됨 | `Idempotency-Key`별로 최초 응답을 저장해 그대로 돌려준다. 같은 키에 다른 내용이 오면 409 | `shop/service/ShopService`, `shop/domain/ShopPurchaseRecord` |
| 동시 요청이 같은 잔액을 읽고 모두 통과함 | 사용자 행을 `SELECT ... FOR UPDATE`로 잠그고 키 확인·차감·기록을 한 트랜잭션에서 처리 | `ShopService.purchase` |
| 관리자 여럿이 같은 제출을 동시에 검수함 | 제출 행 잠금 + `Submission.review`의 상태 확인 | `AdminSubmissionReviewService.review` |
| 잠금 순서가 경로마다 달라 데드락 | 모든 경로가 User → UserQuest/Submission 순서로 잠근다 | `SubmissionService.create`, `AdminSubmissionReviewService.review` 주석 |

`PointLedgerService`는 `Propagation.MANDATORY`입니다. 호출한 쪽의 트랜잭션 안에서만 동작하므로, 상태 변경과 원장 기록이 따로 커밋될 수 없습니다.
설계 배경은 [`docs/decisions/ADR-011-point-ledger.md`](docs/decisions/ADR-011-point-ledger.md)에 있습니다.

---

## 5. 증거: 테스트가 결함을 잡는가

### 가장 위험한 곳부터

테스트 수를 늘리는 대신 사고가 났을 때 피해가 큰 곳에 집중했습니다.

| 위험 | 테스트 | 방식 |
|---|---|---|
| 중복 결제 | `shop/ShopIdempotencyPostgresTest` — 같은 키 20개 동시 요청에 차감 1회, 응답 동일. 서비스를 우회해도 DB 제약이 막는지까지 확인 | PostgreSQL, 실제 커밋 |
| 잔액 초과 사용 | 같은 클래스 — 키가 다른 20개 동시 구매가 잔액 3을 넘겨 쓰지 않음 | PostgreSQL, 실제 커밋 |
| 보상 중복 지급 | `submission/ConcurrentSubmissionReviewPostgresTest` — 관리자 8명이 동시에 승인해도 보상·원장 행 1회. 승인과 반려가 엇갈려도 제출·과제·포인트가 한 결정과 일치 | PostgreSQL, 실제 커밋 |
| 포인트 무한 획득 | `submission/SubmissionFlowIntegrationTest` — 받은 보상을 써버린 뒤 재제출하면, 전액 회수가 불가능하므로 재제출 자체를 거부 | 통합 |
| 잔액과 원장 불일치 | `point/PointLedgerFlowIntegrationTest` — 지급→회수→재승인→구매의 매 단계에서 `SUM(delta) = 잔액` | 통합 |
| 감액 계산 오류 | `submission/domain/LatePenaltyTest`, `quest/domain/QuestRewardTest` — 마감 정각, 1나노초 지각, 날짜 경계, 0 도달, 반올림 | 단위 |
| 남의 자원 접근 | `submission/SubmissionOwnershipIntegrationTest` — 다른 학생이 ID만 바꿔 대신 제출하거나 조회할 수 없음 | 통합 |
| 월 경계 집계 오류 | `point/PointQueryPostgresTest` — `23:59:59.999999`와 `00:00`을 찌르고, SQL 수를 고정해 N+1 방지 | PostgreSQL |
| 구조 규칙 위반 | `architecture/ArchitectureRulesTest` — 계층 의존, 잔액 변경 진입점, 공통 envelope | ArchUnit |

### 통과가 아니라 "실패하는지"를 확인한다

구현과 테스트를 같은 사람(또는 같은 AI)이 쓰면 둘이 같은 오해를 공유할 수 있습니다. 동시성 테스트는 잠금이 이미 있으면 그냥 통과하므로, 통과만으로는 테스트가 잠금을 검증하는지 알 수 없습니다.
그래서 일부러 결함을 넣고 테스트가 실패하는지를 세 가지 방법으로 확인했습니다. 상세 결과와 해석 범위는 [`docs/engineering/test-effectiveness.md`](docs/engineering/test-effectiveness.md)에 있습니다.

**결함 주입** — [`backend/scripts/fault-injection.sh`](backend/scripts/fault-injection.sh)가 결함을 하나 넣고, 그 결함을 잡아야 하는 테스트를 PostgreSQL에서 실행한 뒤 되돌립니다.

| 넣은 결함 | 불변식 | 결과 |
|---|---|---|
| 구매 시 사용자 행 잠금 제거 | `POINT-001`, `SHOP-001` | 탐지 |
| 검수 시 사용자·제출 행 잠금 제거 | `REWARD-003` | 탐지 |
| 제출 시 사용자·과제 행 잠금 제거 | `QUEST-001` | 탐지 |
| 잔액만 바꾸고 원장 기록 생략 | `POINT-002` | 탐지 |
| 재제출 시 전액 회수 가능 여부 확인 제거 | `QUEST-002` | 탐지 |
| 멱등 키 재사용 시 요청 내용 비교 제거 | `SHOP-002` | 탐지 |
| 과제 소유자 확인 제거 | `AUTH-001` | 탐지 |
| 이미 검수한 제출의 재검수 차단 제거 | `REWARD-003` | 탐지 |

리팩터링으로 치환 대상이 사라지면 스크립트가 `NOT_APPLIED`로 실패합니다. 검증 도구가 조용히 무력해지지 않게 하기 위해서입니다.

**변이 테스트(PIT)** — 도메인 클래스 7개(`LatePenalty`, `Submission`, `ReviewDecision`, `QuestReward`, `UserQuest`, `ShopItem`, `ShopPurchaseRecord`)의 조건·경계·반환값을 도구가 바꿉니다. 설정은 [`backend/build.gradle`](backend/build.gradle)의 `pitest` 블록입니다.

| | 첫 실행 | 보강 후 |
|---|---|---|
| 제거된 변이 | 67 / 116 (58%) | 79 / 115 (69%) |
| 테스트 강도(테스트가 닿은 변이 중 제거 비율) | — | 96% |
| 조건 반전 변이 | — | 32 / 32 제거 |

첫 실행이 찾아낸 것이 이 작업의 실제 소득입니다.

- 멱등 키 재사용 판정(`ShopPurchaseRecord.matchesRequest`)에 단위 테스트가 없었습니다. 통합 테스트가 간접적으로만 지나가고 있었습니다.
- `Submission.requireSubmittedBy`, `ShopItem.changeEffectValue`, 수정 시 가격 0 경계에 테스트가 없었습니다.
- `Submission`의 `images.clear()`는 지워도 어떤 테스트도 실패하지 않았습니다. 확인해 보니 죽은 코드여서 삭제했습니다.

남은 미제거 변이는 값을 그대로 돌려주는 getter 33개와 반환값 변이 3개입니다. 69%를 100%로 만들려고 getter 테스트를 쓰지는 않았습니다.

**속성 기반 테스트(jqwik)**

- `submission/domain/LatePenaltyProperties`: 임의의 보상·마감·제출 시각에서 감액 보상이 0 이상·원래 이하이고, 늦을수록 늘지 않는지.
- `submission/domain/SubmissionLifecycleProperties`: 제출·승인·보완 요청·반려를 **임의 순서로 최대 40단계** 실행하면서 매 단계 `QUEST-001`, `QUEST-002`, `REWARD-003`을 확인합니다. 허용되지 않는 행위는 거부되고 상태가 그대로여야 합니다. 사람이 떠올린 시나리오 밖의 순서를 도구가 찾게 하려는 것입니다.

### 이 결과가 말해 주지 않는 것

- 목록에 없는 결함(잘못 이해한 요구사항, 빠진 불변식)은 잡는다고 볼 수 없습니다.
- 변이 테스트 대상은 도메인 클래스 7개입니다. 서비스·컨트롤러·쿼리는 포함하지 않습니다.
- 동시성 테스트는 스레드 8~20개로 경쟁을 만듭니다. 통과가 모든 인터리빙의 안전을 증명하지는 않습니다.
- 변이 테스트와 결함 주입은 CI 필수 검사가 아니라 수동 실행입니다. 수치는 실행한 날(2026-12-06)의 코드 기준입니다.

### "통과"의 의미를 흐리지 않기

- 동시성·잠금·SQL 방언·마이그레이션은 H2가 아닌 실제 PostgreSQL(Testcontainers)에서 검증합니다. 배경은 [`docs/decisions/ADR-006-testcontainers-postgres-integration-tests.md`](docs/decisions/ADR-006-testcontainers-postgres-integration-tests.md).
- Docker가 없으면 이 테스트는 건너뜁니다. **건너뜀은 통과가 아니므로** CI에서는 `REQUIRE_DOCKER_TESTS=true`로 건너뜀을 실패로 바꿉니다(`support/DockerAvailableCondition`).
- 테스트를 지워서 CI를 통과시키지 않는다는 규칙을 저장소 지침에 두었습니다.

---

## 6. AI와 일하는 방식

[`docs/process/ai-workflow.md`](docs/process/ai-workflow.md)에 절차를, [`docs/review/review-policy.md`](docs/review/review-policy.md)에 리뷰 기준을 두었습니다.

**지금까지 해 온 것**

- 저장소 지침으로 AI의 행동 범위를 고정했습니다: 작은 PR, 계약 변경 시 문서 동시 갱신, 테스트 삭제 금지, 건너뛴 테스트는 미검증으로 보고.
- PR마다 AI 리뷰(Codex)를 돌리되, 무엇을 볼지는 체크리스트 ID(`CORE-*`, `API-*`, `TX-*`, `DOMAIN-*`, `TEST-*`)로 정하고 재현 가능한 P0/P1만 보고하게 해 소음을 줄였습니다.
- 구조 규칙은 문장으로 적기 전에 ArchUnit 검사로 먼저 추가합니다. AI가 규칙을 어기면 문서가 아니라 빌드가 막습니다.
- 리뷰 지적이 수정으로 이어진 흔적은 코드 주석에 남아 있습니다. 예: `AdminSubmissionReviewService.review`의 잠금 순서, `SubmissionService.create`의 "일부만 회수하면 포인트를 무한 획득할 수 있다".

**이번에 정리하며 새로 도입한 것** (2026-12-06부터 적용, 이전 PR에는 소급하지 않았습니다)

- 작업 등급: 단순 / 일반 / 핵심. 포인트·보상·상태 전이·권한·동시성은 핵심으로, 조사 → 설계 → 불변식 갱신 → Red/Green → 변이·결함 주입 → 검증 보고 → 맥락을 넘겨받지 않은 리뷰 순서를 따릅니다. 문구 수정에 같은 절차를 요구하지 않습니다.
- 조사와 설계의 분리: 조사에는 현재 코드의 사실만, 설계에는 선택과 버린 대안을 적습니다.
- 검증 보고: 숫자는 Gradle·JUnit·PIT 출력에서 옮기고, "검증하지 않은 것"을 반드시 적습니다. AI의 "확인했습니다"는 증거로 치지 않습니다.
- 리뷰 정책 보강: finding에 불변식 ID, merge를 막지 않는 `TEST-GAP`·`DESIGN-CONCERN`의 분리 보고, 리뷰어가 PR 설명이 아니라 diff·기준 문서·실행 결과만 근거로 삼는다는 Review Contract.
- ADR 템플릿에 버린 대안, 전제, 검증 기준, 재검토 조건을 추가했습니다([`docs/decisions/ADR-TEMPLATE.md`](docs/decisions/ADR-TEMPLATE.md)). 기존 ADR은 이 형식으로 다시 쓰지 않았습니다.

**아직 하지 않은 것**

- AI 리뷰어 자체의 평가(알려진 결함을 심은 PR로 탐지율 측정).
- 변이 테스트·결함 주입의 CI 편입, 절차의 스킬 자동화.

---

## 알고 있는 한계

- 대부분의 H2 통합 테스트는 `@Transactional`이라 요청이 테스트 트랜잭션에 합류합니다. "거부된 요청이 아무것도 남기지 않는다"는 단언은 실제 DB 롤백이 아니라 **쓰기 전에 검증했는가**만 증명합니다. 실제 커밋 위에서 실패를 검증하는 것은 PostgreSQL 테스트들뿐입니다.
- 일반 통합 테스트의 H2는 운영 DB(PostgreSQL)와 방언이 다릅니다. 방언에 의존하는 쿼리는 PostgreSQL 테스트로 따로 확인합니다.
- 지각 일수를 달력 날짜로 셉니다. 23:59 마감을 다음 날 00:01에 내면 2분 지각에 20%가 깎입니다. 테스트(`LatePenaltyTest.penaltyCountsCalendarDaysNotElapsedHours`)로 현재 동작을 고정해 두었고, 규칙 자체는 재검토 대상입니다.
- REST 기준에서 벗어난 경로와, 배포 순서 때문에 함께 받고 있는 이전 HTTP 메서드가 남아 있습니다.

---

## 파일 지도

```text
backend/
├── build.gradle                 PIT·jqwik 설정
├── scripts/fault-injection.sh   결함 주입 검증
└── src/main/java/com/layerstudio/backend/
    ├── submission/      제출·검수 (Submission, LatePenalty, ReviewDecision, 서비스, 컨트롤러)
    ├── userquest/       과제 할당 상태(UserQuest), 마감 초과 HP 페널티
    ├── quest/           QuestReward, QuestTemplate
    ├── point/           포인트 원장(PointLedgerEntry, PointLedgerService), 소비자별 컨트롤러
    ├── shop/            구매 멱등성(ShopService), 효과 전략(service/effect)
    ├── like/            최종 상태를 PUT으로 지정하는 좋아요
    ├── file/            저장소 구현을 숨기는 FileStorage 인터페이스
    ├── user/            User (잔액·EXP·HP 변경 메서드)
    └── global/          공통 envelope, ErrorCode, 전역 예외 처리

backend/src/test/java/com/layerstudio/backend/
├── architecture/    ArchUnit 구조 규칙
├── submission/      도메인 단위·속성 테스트, 동시 검수(PostgreSQL), 소유권, 흐름
├── shop/            멱등성·동시성(PostgreSQL), 효과 레지스트리, 아이템·구매 기록 단위
├── point/           원장 흐름, 월 경계 집계(PostgreSQL)
├── admin/           검수 관리 흐름(재검수 거부 포함)
├── auth/            동시 페널티 1회 적용(PostgreSQL)
├── global/error/    입력 오류가 500이 아닌지
└── support/         Docker 건너뜀을 CI에서 실패로 바꾸는 조건

docs/
├── engineering/     불변식, 테스트 유효성, 테스트 전략
├── process/         AI 협업 워크플로
├── review/          리뷰 정책
└── decisions/       ADR-011 포인트 원장, ADR-006 PostgreSQL 검증, ADR 템플릿
```

문서 안의 이슈·PR 번호와 일부 문서 경로(`api-spec.md`, `domain-model.md` 등)는 비공개 저장소의 것이라 이 저장소에는 없습니다.
