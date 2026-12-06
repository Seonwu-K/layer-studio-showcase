# Layer Studio: 핵심 코드와 검증 방식

Layer Studio는 그림 과제를 퀘스트 형식으로 수행하는 그림 교육 플랫폼입니다.
이 저장소는 Layer Studio의 핵심 코드를 발췌한 것입니다.
원본은 운영 중인 서비스의 비공개 저장소입니다. 원본은 Next.js와 Spring Boot로 구성한 모노레포입니다.
이 저장소에는 제품 판단과 설계 의도를 설명하는 데 필요한 파일만 옮겼습니다.

- 이 저장소는 읽기 전용 발췌본입니다. 일부 파일만 있으므로 빌드할 수 없습니다.
- 이 문서의 수치는 원본 저장소에서 실행한 결과입니다.
- 패키지 경로는 원본과 같습니다.
- 커밋 이력, 설정, 인프라 코드, 화면 컴포넌트, 리소스는 포함하지 않았습니다.
- 서버: Java 21, Spring Boot 3.5, JPA, PostgreSQL, Flyway, JUnit 5, Testcontainers, ArchUnit, jqwik, PIT
- 웹: TypeScript, Next.js, Playwright
- 운영: AWS EC2, Docker Compose, Vercel, GitHub Actions

## 이 저장소의 목적

구현에 AI 코딩 도구를 많이 사용했습니다.
그래서 다음 세 가지를 사람이 정하고 확인하는 것을 원칙으로 했습니다.

1. **기준**: 지켜야 하는 규칙을 코드보다 먼저 정의합니다. 규칙마다 ID를 붙입니다. 자세한 내용은 [불변식](docs/engineering/invariants.md)에 있습니다.
2. **구조**: 한 규칙은 한 곳에서만 지키도록 책임을 나눕니다. 2장부터 4장까지가 이 내용입니다.
3. **증거**: 결함을 넣었을 때 테스트가 실패하는지 확인합니다. 테스트 통과만으로는 증거로 보지 않습니다. 자세한 내용은 [테스트 유효성](docs/engineering/test-effectiveness.md)에 있습니다.

| 질문 | 먼저 읽을 파일 |
|---|---|
| 도메인 규칙을 객체에 어떻게 넣었는가 | `submission/domain/Submission.java`, `LatePenalty.java`, `userquest/domain/UserQuest.java` |
| 포인트 잔액을 어떻게 보호하는가 | `point/service/PointLedgerService.java`, `shop/service/ShopService.java`, ADR-011 |
| 테스트가 결함을 찾는지 어떻게 확인하는가 | `docs/engineering/test-effectiveness.md`, `backend/scripts/fault-injection.sh` |
| AI와 어떤 절차로 작업하는가 | `AGENTS.md`, `.claude/hooks/guard-hard-rules.py`, `docs/process/ai-workflow.md` |
| 화면의 동작을 어떻게 검증하는가 | `frontend/e2e/feature-map.ts`, `frontend/e2e/quest-core-loop.spec.ts` |
| 사용자의 문제를 어떤 기능으로 해결했는가 | `frontend/lib/teacher-dashboard.ts`, `operationalreport/`, `frontend/lib/shop-purchase.ts` |

## 제품과 운영

### 제품이 해결하는 문제

Layer Studio의 사용자는 두 종류입니다. 그림을 배우는 학생과 과제를 검수하는 선생님입니다.

- 학생의 문제: 그림 과제를 꾸준히 제출하기 어렵습니다. 그래서 과제를 퀘스트로 만들었습니다. 학생은 과제를 제출하고 보상을 받습니다. 승인된 작품은 성장 기록으로 남습니다.
- 선생님의 문제: 과제 할당, 검수, 피드백을 반복해야 합니다. 그래서 관리자 화면은 반복 작업의 속도를 우선합니다.

만들지 않기로 한 기능도 정했습니다. 제출물 자동 승인, 실시간 채팅, 네이티브 앱, 출석 보상은 범위에 넣지 않았습니다.
첫 범위는 "과제 확인, 제출, 검수와 보완 요청, 기록 축적"이 실제로 동작하는 것이었습니다.

### 만든 범위

| 영역 | 내용 |
|---|---|
| 서버 | API, 도메인 모델, DB 스키마와 마이그레이션 |
| 웹 | 학생 화면, 관리자 화면. 화면 구현은 AI에 많이 맡겼습니다. 화면의 동작은 E2E 테스트와 기능 목록으로 검증합니다 |
| 운영 도구 | 선생님 대시보드, 검수 대기열, 사용자 활동 조회, 운영 리포트 관리 |
| 인프라 | AWS EC2와 Docker Compose 배포, Vercel 배포, GitHub Actions의 CI와 배포 |
| 운영 | DB 백업과 시점 복원(PITR), 월별 복원 리허설, 외부 감시와 알림 |

### 사용자의 문제에서 시작한 기능

- **선생님 대시보드** (`frontend/lib/teacher-dashboard.ts`). 선생님은 "오늘 어떤 학생을 확인해야 하는가"를 알기 어려웠습니다. 대시보드는 확인이 필요한 학생을 계산합니다. 기준은 두 가지입니다. HP가 30 이하인 학생입니다. 진행 중인 과제가 있는데 7일 동안 제출이 없는 학생입니다. 이 계산은 화면에서 분리했습니다. 그래서 기준을 단위 테스트로 고정할 수 있습니다.
- **운영 리포트** (`operationalreport/`). 학생이 버그와 개선 요청을 서비스 안에서 보냅니다. 서버는 리포트를 저장하고 커밋한 후에 알림을 보냅니다(`OperationalReportNotificationListener`). 알림 전송이 실패해도 리포트는 남습니다. 전송 결과는 `SENT`, `FAILED`, `SKIPPED`로 기록합니다.
- **구매 재시도** (`frontend/lib/shop-purchase.ts`). 모바일에서는 구매 응답을 받지 못하는 일이 있습니다. 이때 사용자가 다시 누르면 포인트를 두 번 차감할 수 있습니다. 웹은 확정되지 않은 구매의 멱등 키를 사용자별로 보관합니다. 화면을 다시 열어도 같은 키로 재시도합니다. 서버는 같은 키의 요청을 한 번만 차감합니다(`SHOP-001`).
- **재제출과 보상 회수** (`submission/service/SubmissionService.java`). 승인받은 과제를 다시 제출할 수 있습니다. 이때 이전 보상을 일부만 회수하면 학생이 포인트를 계속 얻을 수 있습니다. 그래서 전액을 회수할 수 없으면 재제출을 거부합니다(`QUEST-002`).

### 운영 중에 발생한 사고와 변경한 것

**2026-08-31: 운영 DB의 데이터를 잃었습니다**

- 무료 요금제의 호스팅 DB가 삭제되었습니다. 백업이 없었습니다. 사용자, 제출물, 포인트 데이터를 복구할 수 없었습니다.
- 원인은 두 가지입니다. 무료 요금제의 수명 제한을 알고 있었습니다. 그러나 백업을 자동화하지 않았습니다.
- 변경한 것은 다음과 같습니다.
  - DB를 직접 운영하는 서버로 옮겼습니다.
  - 전체 백업과 증분 백업을 정해진 시각에 자동으로 실행합니다.
  - 시점 복원(PITR) 절차를 문서로 만들었습니다. 복원 리허설은 월별로 실행합니다.
  - 외부 감시가 백업 상태를 확인하고 문제를 알립니다.
- 배경과 결정은 비공개 저장소의 ADR과 사고 기록에 있습니다.

**2026-09-02: 복원 리허설이 운영 백업 저장소에 영향을 주었습니다**

- 리허설 서버에서 배포 스크립트를 실행했습니다. 그러자 리허설 서버의 WAL 파일이 운영 백업 저장소에 기록되었습니다.
- 원인은 틀린 가정입니다. "배포 스크립트는 DB 컨테이너를 변경하지 않는다"고 문서에 적었습니다. 그러나 Docker Compose는 의존하는 서비스의 설정이 다르면 그 서비스를 먼저 다시 만듭니다.
- 이 사고는 원인과 함께 사고 기록에 남겼습니다. 사고 기록은 재발 방지에 필요한 사고만 기록합니다.

두 사고의 공통 원인은 확인하지 않은 가정입니다. 그래서 지금은 가정을 실행 결과로 확인합니다. 5장의 결함 주입과 월별 복원 리허설이 그 예입니다.

---

## 서비스의 핵심 흐름

학생이 과제를 제출합니다. 관리자가 제출을 검수합니다.
관리자가 승인하면 학생은 보상(EXP와 포인트)을 받습니다.
마감 후에 제출하면 보상이 줄어듭니다. 학생은 포인트를 상점에서 사용합니다.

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

이 문서의 코드 경로는 `backend/src/main/java/com/layerstudio/backend/`를 기준으로 합니다.
테스트 경로는 `backend/src/test/java/com/layerstudio/backend/`를 기준으로 합니다.

---

## 1. 기준: 불변식을 먼저 정한다

이 서비스는 포인트를 지급하고 차감합니다.
그래서 요청의 순서, 횟수, 동시 실행과 관계없이 지켜야 하는 규칙을 불변식으로 정의했습니다.
불변식은 문서 한 곳에 ID와 함께 있습니다. 구현, 테스트, 리뷰는 같은 ID를 사용합니다.
전체 표는 [`docs/engineering/invariants.md`](docs/engineering/invariants.md)에 있습니다.

| ID | 불변식 | 지키는 지점 | 검증 |
|---|---|---|---|
| `POINT-001` | 요청이 동시에 와도 잔액은 음수가 되지 않는다 | `User.changePoint`, 사용자 행 잠금 | 멱등 키가 서로 다른 구매 20건을 동시에 요청한다(PostgreSQL) |
| `POINT-002` | `SUM(원장 delta) = 잔액` | `PointLedgerService.record`가 잔액과 원장을 함께 변경한다 | 지급, 회수, 재승인, 구매의 각 단계에서 두 값을 비교한다 |
| `POINT-003` | 사유와 대상이 같은 포인트 이동은 한 번만 기록한다 | 원장의 유니크 제약 `(reason, ref_type, ref_id)` | 관리자 8명이 동시에 승인한다 |
| `TX-001` | 잔액은 원장 서비스만 변경한다. 원장 서비스는 호출자의 트랜잭션 안에서만 동작한다 | `Propagation.MANDATORY` | ArchUnit 규칙 |
| `SHOP-001` | 같은 멱등 키의 요청은 여러 번 와도 한 번만 차감한다. 응답도 같다 | 유니크 제약 `(user_id, idempotency_key)`, 사용자 행 잠금 | 같은 멱등 키로 20건을 동시에 요청한다 |
| `SHOP-002` | 같은 멱등 키로 다른 내용을 요청하면 거부한다 | `ShopPurchaseRecord.matchesRequest` | 단위 테스트, PostgreSQL 테스트 |
| `QUEST-001` | 과제 상태는 최신 제출의 상태와 항상 대응한다 | `Submission.submit`과 `review`가 두 상태를 함께 변경한다 | 임의 순서의 상태 전이를 실행하는 속성 기반 테스트 |
| `QUEST-002` | 재제출하면 이전 보상을 전액 회수한다. 전액 회수할 수 없으면 재제출을 거부한다 | `User.canPayBack`을 확인한 후 회수한다 | 통합 테스트, 속성 기반 테스트 |
| `REWARD-001`~`003` | 감액한 보상은 0 이상이고 원래 보상 이하다. 늦게 제출할수록 보상은 늘지 않는다. 한 제출에는 보상을 한 번만 지급한다 | `QuestReward`, `LatePenalty`, `Submission.review` | 속성 기반 테스트, 동시성 테스트 |
| `AUTH-001` | 학생은 자신의 과제와 제출에만 접근한다 | `UserQuest.requireOwnedBy` 등 | 다른 학생의 세션으로 접근한다 |

검증 칸이 비어 있는 불변식은 "지킨다"고 쓰지 않습니다. 이것이 문서의 규칙입니다.
좋아요 중복 방지와 파일 소유 규칙에는 제약과 테스트가 있습니다. 그러나 아직 ID를 붙이지 않았습니다.
이런 규칙은 불변식 문서의 마지막 절에 따로 기록했습니다.

---

## 2. REST API 설계 기준

설계 기준은 원본 저장소의 API 명세에 있습니다. 테스트로 검사할 수 있는 기준은 테스트로 검사합니다.

| 기준 | 이유 | 코드 |
|---|---|---|
| 소비자별로 경로를 나눈다. 관리자 경로는 `/api/admin/**`이다. 현재 사용자 경로는 `/api/me/**`이다 | `/api/me`는 사용자 ID를 입력으로 받지 않는다. 사용자 ID는 세션에서 읽는다. 경로를 보면 권한 범위를 알 수 있다 | `point/controller/MyPointController`, `AdminPointController` |
| 성공 응답은 `{data}`이다. 실패 응답은 `{status, code, message}`이다 | 프론트엔드가 한 가지 응답 형식만 처리한다 | `global/api/ApiResponse`, `global/error/ErrorResponse` |
| 요청이 계약에 맞지 않으면 400이다. 요청은 맞지만 현재 상태와 충돌하면 409이다 | 클라이언트가 두 경우를 구분한다. 400이면 요청을 수정한다. 409이면 상태가 바뀐 후에 다시 요청한다 | `global/error/ErrorCode` |
| 예상할 수 있는 입력 오류에는 500을 사용하지 않는다 | 500을 사용하면 클라이언트 오류가 서버 장애로 기록된다. 운영 로그에서 실제 장애를 찾기 어렵다 | `global/error/GlobalExceptionHandler` |
| 재시도해도 결과가 같아야 하는 쓰기 요청은 계약에 명시한다 | 모바일 환경에서는 응답을 받지 못해 재시도하는 일이 자주 있다 | 좋아요는 `PUT`으로 최종 상태를 지정한다(`like/controller/ArchiveLikeController`). 구매는 `Idempotency-Key` 헤더를 사용한다(`shop/controller/ShopController`) |
| `PUT`은 전체를 교체한다. `PATCH`는 일부를 수정한다 | 메서드를 보면 요청에 없는 필드의 처리 방식을 알 수 있다 | `shop/controller/AdminShopItemController` |

**테스트로 검사하는 기준**

- `architecture/ArchitectureRulesTest`는 컨트롤러의 세 가지 규칙을 검사합니다. 컨트롤러는 공통 응답 형식만 반환합니다. 컨트롤러는 Repository에 직접 의존하지 않습니다. 컨트롤러는 `@Transactional`을 사용하지 않습니다.
- `global/error/ClientErrorResponseIntegrationTest`는 다음 입력에 500을 반환하지 않는지 검사합니다: 없는 경로, 잘못된 메서드, enum에 없는 쿼리 값, 숫자 위치의 문자, 누락된 필수 파라미터.

**선택한 것과 그 이유**

- `GlobalExceptionHandler`는 `IllegalArgumentException` 전체를 400으로 변환하지 않습니다. 전체를 변환하면 서버 코드의 버그도 클라이언트 오류로 기록됩니다. 그래서 원인이 명확한 예외 타입만 지정해서 처리합니다.
- 수정 API의 HTTP 메서드를 기준에 맞게 변경했습니다. 이때 이전 메서드도 계속 허용했습니다. 프론트엔드와 백엔드를 따로 배포하기 때문입니다. 이전 메서드를 막으면 배포 사이의 시간에 이전 클라이언트가 실패합니다.
- 기준에 맞지 않지만 수정하지 않은 항목이 있습니다. `/api/gallery`는 단수형입니다. `/purchase` 경로는 동사입니다. 성공 응답은 모두 200입니다. 수정하면 기존 소비자가 실패하므로 그대로 두었습니다. 이 항목들은 API 명세의 "알려진 예외" 절에 기록했습니다.

---

## 3. 객체지향: 책임의 경계

### 상태를 묻지 않고 일을 요청한다 (Tell, Don't Ask)

이전에는 서비스가 `submission.getStatus()`로 상태를 읽었습니다. 그리고 서비스가 검수 가능 여부를 판단했습니다.
보상도 서비스의 private 메서드가 계산했습니다.
지금은 `Submission`이 이 일을 모두 처리합니다.

```java
// submission/service/AdminSubmissionReviewService
submission.review(request.decision(), request.reworkDueAt(), reviewedAt);
```

`Submission.review`는 다음 순서로 동작합니다.

1. 제출이 검수 대기 상태인지 확인합니다.
2. 지각 감액을 적용해서 보상을 계산합니다.
3. 제출의 상태를 변경합니다.
4. 과제(`UserQuest`)의 상태, 보상, 보완 마감을 변경합니다.

서비스에는 도메인 객체가 처리할 수 없는 일만 있습니다. 잠금 순서, 피드백과 아카이브 저장, 원장 기록입니다.

getter를 모두 삭제하지는 않았습니다. 응답 DTO를 만드는 데 쓰는 getter는 유지했습니다.
판단에 쓰던 getter만 메서드 호출로 바꿨습니다.
해당 메서드는 `userQuest.requireSubmittableBy`, `submission.requireSubmittedBy`, `user.canAfford`, `purchaseRecord.matchesRequest`입니다.

### 유효한 객체만 생성한다

| 객체 | 생성 방법 | 생성할 때 보장하는 것 |
|---|---|---|
| `submission/domain/Submission` | `Submission.submit(...)`. 생성자는 private이다 | 다른 사람의 과제에는 제출을 생성할 수 없다. 검수 대기 중인 과제에도 생성할 수 없다. 상태는 항상 `PENDING`으로 시작한다. 지각 감액은 생성할 때 확정한다 |
| `userquest/domain/UserQuest` | `UserQuest.assign(...)`. 생성자는 private이다 | 비활성 템플릿은 할당할 수 없다. 마감은 할당 시각보다 뒤여야 한다. 상태는 항상 `ASSIGNED`로 시작한다 |
| `submission/domain/LatePenalty` | `LatePenalty.of(dueAt, submittedAt)` | 감액율은 마감 시각과 제출 시각으로만 계산한다. 외부에서 감액율을 지정할 수 없다 |
| `quest/domain/QuestReward` | record | EXP와 포인트는 음수가 될 수 없다 |
| `shop/domain/ShopItem` | 생성자 | 가격은 0 이상이다. 회복량은 회복 아이템에만 있고 범위는 1~100이다 |

이전에는 `new Submission(..., status, isLate, penaltyRate)`처럼 상태와 감액율을 외부에서 받았습니다.
테스트 픽스처도 임의의 상태를 직접 넣었습니다.
지금은 테스트도 제출과 검수를 실제로 실행해서 상태를 만듭니다.

### 타입으로 입력 범위를 제한한다

`submission/domain/ReviewDecision`은 검수 결과로 `APPROVED`, `REWORK_REQUESTED`, `REJECTED` 세 값만 허용합니다.
`SubmissionStatus`를 그대로 받으면 `PENDING`도 검수 결과로 입력할 수 있습니다.
그러면 제출은 `PENDING`인데 과제는 `REJECTED`인 상태가 생깁니다.
`ReviewDecision`을 사용하면 API 계약에서 이 입력을 받을 수 없습니다.

### 변경 지점을 한 곳에 둔다

**포인트 잔액**

- `User.changePoint`는 `point/service/PointLedgerService`만 호출합니다.
- ArchUnit 규칙 `onlyPointLedgerServiceChangesPointBalance`가 이 규칙을 빌드에서 검사합니다.
- 그래서 잔액만 바뀌고 원장 기록이 빠지는 경로가 없습니다.

**상점 효과**

- 효과 종류마다 `shop/service/effect/ShopItemEffect` 구현이 하나씩 있습니다.
- `ShopService`는 효과 종류에 따라 분기하지 않습니다.
- 효과를 추가할 때는 enum 값과 구현 클래스를 추가합니다. 구매 흐름은 수정하지 않습니다. 구매 흐름에는 멱등 키 확인, 잠금, 원장 기록이 있습니다.
- 구현이 없는 효과 종류가 있으면 `ShopItemEffects`가 애플리케이션 기동을 실패시킵니다. 이 검사가 없으면 구매 요청이 온 후에 500 오류로 문제를 알게 됩니다.

**선택한 것과 그 이유**

- 도메인 객체가 `BusinessException`을 던집니다. `BusinessException`은 HTTP 상태가 있는 `ErrorCode`를 포함합니다. 따라서 도메인이 표현 계층의 개념에 의존합니다. 도메인 전용 예외를 만들고 변환하는 방법도 있습니다. 그러나 규칙을 위반한 위치에서 위반한 규칙을 바로 알리는 방법을 선택했습니다. 변환 계층을 유지하는 비용이 더 크다고 판단했습니다.
- 효과 종류는 현재 세 가지입니다. 종류가 고정이면 `switch`가 더 단순합니다. 구현을 분리한 이유는 구매 흐름을 보호하기 위해서입니다. 구매 흐름은 포인트를 차감하는 코드입니다. 효과를 추가할 때마다 이 코드를 수정하지 않도록 했습니다.

---

## 4. 동시성과 멱등성

### 같은 변경을 두 번 적용하지 않는 방법

| 문제 | 방법 | 코드 |
|---|---|---|
| 한 제출에 보상을 두 번 지급한다 | 원장에 유니크 제약 `(reason, ref_type, ref_id)`이 있다. 코드에 결함이 있어도 DB가 중복 기록을 거부한다 | `point/domain/PointLedgerEntry` |
| 구매 요청을 재시도해서 두 번 차감한다 | `Idempotency-Key`별로 첫 응답을 저장한다. 같은 키의 요청에는 저장한 응답을 반환한다. 같은 키로 다른 내용을 요청하면 409를 반환한다 | `shop/service/ShopService`, `shop/domain/ShopPurchaseRecord` |
| 동시 요청이 같은 잔액을 읽고 모두 성공한다 | `SELECT ... FOR UPDATE`로 사용자 행을 잠근다. 멱등 키 확인, 차감, 기록을 한 트랜잭션에서 처리한다 | `ShopService.purchase` |
| 관리자 여러 명이 같은 제출을 동시에 검수한다 | 제출 행을 잠근다. `Submission.review`가 상태를 확인한다 | `AdminSubmissionReviewService.review` |
| 경로마다 잠금 순서가 달라서 데드락이 발생한다 | 모든 경로가 User를 먼저 잠근다. 그 후에 UserQuest 또는 Submission을 잠근다 | `SubmissionService.create`, `AdminSubmissionReviewService.review`의 주석 |

`PointLedgerService`의 전파 속성은 `Propagation.MANDATORY`입니다.
그래서 `PointLedgerService`는 호출자의 트랜잭션 안에서만 동작합니다.
상태 변경과 원장 기록은 항상 같은 트랜잭션에서 커밋됩니다.
설계 배경은 [`docs/decisions/ADR-011-point-ledger.md`](docs/decisions/ADR-011-point-ledger.md)에 있습니다.

---

## 5. 증거: 테스트가 결함을 찾는가

### 피해가 큰 위험을 먼저 검증한다

테스트 수를 늘리는 것을 목표로 하지 않았습니다. 사고가 발생하면 피해가 큰 위험을 먼저 검증했습니다.

| 위험 | 테스트 | 방식 |
|---|---|---|
| 중복 결제 | `shop/ShopIdempotencyPostgresTest`. 같은 멱등 키로 20건을 동시에 요청한다. 차감은 1회이고 응답은 모두 같다. 서비스를 거치지 않는 쓰기도 DB 제약이 거부하는지 확인한다 | PostgreSQL, 실제 커밋 |
| 잔액 초과 사용 | 같은 클래스. 멱등 키가 서로 다른 구매 20건을 동시에 요청한다. 사용한 포인트는 잔액 3을 넘지 않는다 | PostgreSQL, 실제 커밋 |
| 보상 중복 지급 | `submission/ConcurrentSubmissionReviewPostgresTest`. 관리자 8명이 동시에 승인한다. 보상 지급과 원장 기록은 1회다. 승인과 반려를 동시에 요청하면 제출, 과제, 포인트가 한 가지 결정과 일치한다 | PostgreSQL, 실제 커밋 |
| 포인트 무한 획득 | `submission/SubmissionFlowIntegrationTest`. 학생이 받은 보상을 사용한 후에 재제출한다. 전액 회수를 할 수 없으므로 재제출을 거부한다 | 통합 |
| 잔액과 원장의 불일치 | `point/PointLedgerFlowIntegrationTest`. 지급, 회수, 재승인, 구매의 각 단계에서 `SUM(delta) = 잔액`을 확인한다 | 통합 |
| 감액 계산 오류 | `submission/domain/LatePenaltyTest`, `quest/domain/QuestRewardTest`. 마감 정각, 1나노초 지각, 날짜 경계, 보상 0, 반올림을 확인한다 | 단위 |
| 다른 사용자의 자원 접근 | `submission/SubmissionOwnershipIntegrationTest`. 다른 학생이 ID를 바꿔서 요청한다. 제출과 조회를 모두 거부한다 | 통합 |
| 월 경계 집계 오류 | `point/PointQueryPostgresTest`. `23:59:59.999999`와 `00:00`의 기록을 확인한다. SQL 실행 횟수도 고정해서 N+1 쿼리를 방지한다 | PostgreSQL |
| 구조 규칙 위반 | `architecture/ArchitectureRulesTest`. 계층 의존 방향, 잔액 변경 진입점, 공통 응답 형식을 검사한다 | ArchUnit |

### 결함을 넣고 테스트가 실패하는지 확인한다

구현과 테스트를 같은 사람이 작성하면 둘에 같은 오해가 들어갈 수 있습니다. 같은 AI가 작성해도 마찬가지입니다.
동시성 테스트는 잠금이 있으면 통과합니다. 그러나 테스트 통과만으로는 테스트가 잠금을 검증하는지 알 수 없습니다.
그래서 코드에 결함을 넣고 테스트가 실패하는지 세 가지 방법으로 확인했습니다.
상세 결과와 해석 범위는 [`docs/engineering/test-effectiveness.md`](docs/engineering/test-effectiveness.md)에 있습니다.

**결함 주입**

[`backend/scripts/fault-injection.sh`](backend/scripts/fault-injection.sh)는 다음 순서로 동작합니다.

1. 코드에 결함 하나를 넣습니다.
2. 그 결함을 찾아야 하는 테스트를 PostgreSQL에서 실행합니다.
3. 코드를 원래 상태로 되돌립니다.

| 넣은 결함 | 불변식 | 결과 |
|---|---|---|
| 구매할 때 사용자 행 잠금을 제거한다 | `POINT-001`, `SHOP-001` | 탐지 |
| 검수할 때 사용자 행과 제출 행 잠금을 제거한다 | `REWARD-003` | 탐지 |
| 제출할 때 사용자 행과 과제 행 잠금을 제거한다 | `QUEST-001` | 탐지 |
| 잔액만 변경하고 원장 기록을 생략한다 | `POINT-002` | 탐지 |
| 재제출할 때 전액 회수 가능 여부 확인을 제거한다 | `QUEST-002` | 탐지 |
| 멱등 키를 재사용할 때 요청 내용 비교를 제거한다 | `SHOP-002` | 탐지 |
| 과제 소유자 확인을 제거한다 | `AUTH-001` | 탐지 |
| 검수가 끝난 제출의 재검수 차단을 제거한다 | `REWARD-003` | 탐지 |

리팩터링 후에 스크립트가 치환할 코드를 찾지 못하면 스크립트는 `NOT_APPLIED`로 실패합니다.
이 처리가 없으면 결함이 들어가지 않은 상태에서 테스트가 통과합니다. 그러면 스크립트가 잘못된 성공을 보고합니다.

**변이 테스트(PIT)**

PIT는 도메인 클래스 7개의 조건, 경계값, 반환값을 변경합니다.
대상 클래스는 `LatePenalty`, `Submission`, `ReviewDecision`, `QuestReward`, `UserQuest`, `ShopItem`, `ShopPurchaseRecord`입니다.
설정은 [`backend/build.gradle`](backend/build.gradle)의 `pitest` 블록에 있습니다.

| 항목 | 첫 실행 | 테스트 보강 후 |
|---|---|---|
| 제거한 변이 | 67 / 116 (58%) | 79 / 115 (69%) |
| 테스트 강도(테스트가 실행한 변이 중 제거한 비율) | 기록하지 않음 | 96% |
| 조건 반전 변이 | 기록하지 않음 | 32 / 32 제거 |

첫 실행에서 다음 문제를 찾았습니다.

- 멱등 키 재사용을 판정하는 `ShopPurchaseRecord.matchesRequest`에 단위 테스트가 없었습니다. 통합 테스트만 이 메서드를 간접적으로 실행했습니다.
- `Submission.requireSubmittedBy`와 `ShopItem.changeEffectValue`에 테스트가 없었습니다. 아이템을 수정할 때의 가격 0 경계에도 테스트가 없었습니다.
- `Submission`의 `images.clear()`를 삭제해도 실패하는 테스트가 없었습니다. 이 코드는 실행 결과에 영향이 없는 코드였습니다. 그래서 삭제했습니다.

제거하지 못한 변이는 36개입니다. 33개는 값을 그대로 반환하는 getter의 변이입니다. 3개는 반환값 변이입니다.
제거 비율을 높일 목적으로 getter 테스트를 추가하지는 않았습니다.

**속성 기반 테스트(jqwik)**

- `submission/domain/LatePenaltyProperties`는 임의의 보상, 마감 시각, 제출 시각을 생성합니다. 그리고 두 가지를 확인합니다. 감액한 보상은 0 이상이고 원래 보상 이하입니다. 늦게 제출할수록 보상은 늘지 않습니다.
- `submission/domain/SubmissionLifecycleProperties`는 제출, 승인, 보완 요청, 반려를 임의의 순서로 실행합니다. 한 번에 최대 40단계를 실행합니다. 각 단계에서 `QUEST-001`, `QUEST-002`, `REWARD-003`을 확인합니다. 허용하지 않는 행위는 거부되어야 합니다. 거부 후에 상태가 바뀌면 안 됩니다. 이 테스트의 목적은 사람이 예상하지 못한 실행 순서를 찾는 것입니다.

### 화면의 동작도 같은 원칙으로 검증한다

- `frontend/e2e/feature-map.ts`는 사용자 기능 38개의 목록입니다. 각 기능에는 그 기능을 검증하는 Playwright 스펙이 연결되어 있습니다.
- 현재 35개 기능에 스펙이 있습니다. 스펙이 없는 기능은 3개입니다: 디스코드 인증 회원가입, 디스코드 로그인, 아카이브 공개와 대표 이미지 운영. 앞의 두 기능은 외부 인증이 필요합니다.
- `frontend/e2e/feature-map.test.ts`는 기능 목록과 스펙 파일이 일치하는지 검사합니다. 스펙을 삭제하고 목록을 수정하지 않으면 이 테스트가 실패합니다.
- `frontend/e2e/feature-map-coverage.ts`는 검증한 기능과 검증하지 않은 기능을 출력합니다. 그래서 검증하지 않은 범위를 숨길 수 없습니다.
- `frontend/e2e/quest-core-loop.spec.ts`는 핵심 흐름 전체를 브라우저에서 실행합니다. 관리자가 과제를 만들고 할당합니다. 학생이 제출합니다. 관리자가 승인합니다. 그 후에 학생의 포인트가 보상만큼 늘었는지 확인합니다.
- E2E 테스트는 CI 필수 검사입니다(`.github/workflows/e2e.yml`).

### 이 결과로 알 수 없는 것

- 목록에 없는 결함은 테스트가 찾는다고 말할 수 없습니다. 예: 잘못 이해한 요구사항, 정의하지 않은 불변식.
- 변이 테스트의 대상은 도메인 클래스 7개입니다. 서비스, 컨트롤러, 쿼리는 대상이 아닙니다.
- 동시성 테스트는 스레드 8~20개로 경쟁 상태를 만듭니다. 테스트 통과는 모든 실행 순서가 안전하다는 증명이 아닙니다.
- 변이 테스트와 결함 주입은 수동으로 실행합니다. CI 필수 검사에는 포함하지 않았습니다.
- 수치는 2026-12-06의 코드를 기준으로 합니다.

### 통과의 의미를 정확하게 유지한다

- 동시성, 잠금, SQL 방언, 마이그레이션은 실제 PostgreSQL(Testcontainers)에서 검증합니다. H2에서는 검증하지 않습니다. 배경은 [`docs/decisions/ADR-006-testcontainers-postgres-integration-tests.md`](docs/decisions/ADR-006-testcontainers-postgres-integration-tests.md)에 있습니다.
- Docker가 없으면 PostgreSQL 테스트를 건너뜁니다. 건너뛴 테스트는 통과한 테스트가 아닙니다. 그래서 CI에서는 `REQUIRE_DOCKER_TESTS=true`를 설정합니다. 이 설정이 있으면 건너뛴 테스트는 실패로 처리됩니다(`support/DockerAvailableCondition`).
- 저장소 지침에 "CI를 통과시키려고 테스트를 삭제하지 않는다"는 규칙이 있습니다.

---

## 6. AI와 작업하는 방식

코딩 에이전트는 Claude Code와 Codex를 사용합니다. Claude Code로 구현하고 Codex로 PR을 리뷰합니다.

| 파일 | 역할 |
|---|---|
| [`AGENTS.md`](AGENTS.md), [`backend/AGENTS.md`](backend/AGENTS.md) | 두 에이전트가 함께 읽는 공통 규칙과 리뷰 기준 |
| [`.claude/hooks/guard-hard-rules.py`](.claude/hooks/guard-hard-rules.py) | 반드시 지켜야 하는 규칙을 실행 전에 검사하는 훅 |
| [`.agents/skills/`](.agents/skills) | 계약과 스키마 변경, 운영, 문서, PR 리뷰 대응의 작업 절차 |
| [`docs/process/ai-workflow.md`](docs/process/ai-workflow.md) | 작업 등급별 절차 |
| [`docs/review/review-policy.md`](docs/review/review-policy.md) | 리뷰 기준 |

문서의 규칙은 AI가 지킨다는 보장이 없습니다. 그래서 위반하면 되돌리기 어려운 규칙은 훅으로 막습니다.
훅은 세 가지를 차단합니다: `main` 브랜치 직접 push, 비밀값 파일 접근, 테스트 파일 삭제.
나머지 규칙은 문서에 둡니다. 훅이 많으면 정상 작업도 차단되기 때문입니다.
훅 자체의 결함도 Codex 리뷰에서 찾아 수정했습니다. 수정 내용은 훅의 주석에 있습니다.

**이전부터 적용한 것**

- 저장소 지침으로 AI의 작업 범위를 제한했습니다. 지침의 내용은 다음과 같습니다.
  - PR을 작게 유지합니다.
  - 계약을 변경하면 문서도 함께 수정합니다.
  - 테스트를 삭제하지 않습니다.
  - 건너뛴 테스트는 "검증하지 않음"으로 보고합니다.
- 모든 PR에 AI 리뷰(Codex)를 실행합니다. 검토 항목은 체크리스트 ID(`CORE-*`, `API-*`, `TX-*`, `DOMAIN-*`, `TEST-*`)로 정했습니다. AI 리뷰는 재현할 수 있는 P0과 P1만 보고합니다. 그래서 중요하지 않은 지적이 줄었습니다.
- 구조 규칙은 문서보다 먼저 ArchUnit 검사로 추가합니다. AI가 규칙을 위반하면 빌드가 실패합니다.
- 리뷰 지적을 반영한 내용은 코드 주석에 있습니다. 예: `AdminSubmissionReviewService.review`의 잠금 순서, `SubmissionService.create`의 주석("일부만 회수하면 포인트를 무한 획득할 수 있다").

**2026-12-06부터 적용한 것**

다음 항목은 이 저장소를 정리하면서 추가했습니다. 이전 PR에는 적용하지 않았습니다.

- **작업 등급**: 작업을 단순, 일반, 핵심으로 나눕니다. 포인트, 보상, 상태 전이, 권한, 동시성을 변경하는 작업은 핵심 등급입니다. 핵심 등급은 다음 순서를 따릅니다: 조사, 설계, 불변식 갱신, Red/Green, 변이 테스트와 결함 주입, 검증 보고, 리뷰. 리뷰어는 구현 세션의 맥락을 받지 않습니다. 문구 수정 같은 단순 작업에는 이 절차를 적용하지 않습니다.
- **조사와 설계의 분리**: 조사 문서에는 현재 코드의 사실만 기록합니다. 설계 문서에는 선택한 방법과 선택하지 않은 대안을 기록합니다.
- **검증 보고**: 수치는 Gradle, JUnit, PIT의 출력에서 가져옵니다. 검증하지 않은 항목도 반드시 기록합니다. AI가 "확인했습니다"라고 쓴 문장은 증거로 인정하지 않습니다.
- **리뷰 정책**: 세 가지를 추가했습니다.
  - finding에 불변식 ID를 기록합니다.
  - `TEST-GAP`과 `DESIGN-CONCERN`은 merge를 막지 않습니다. 이 두 항목은 finding과 분리해서 보고합니다.
  - Review Contract를 정했습니다. 리뷰어는 diff, 기준 문서, 실행 결과만 근거로 사용합니다. PR 설명은 근거로 사용하지 않습니다.
- **ADR 템플릿**: 선택하지 않은 대안, 전제, 검증 기준, 재검토 조건 항목을 추가했습니다([`docs/decisions/ADR-TEMPLATE.md`](docs/decisions/ADR-TEMPLATE.md)). 기존 ADR은 새 형식으로 다시 작성하지 않았습니다.

**아직 적용하지 않은 것**

- AI 리뷰어의 평가. 결함을 넣은 PR로 AI 리뷰어의 탐지율을 측정하는 일입니다.
- 변이 테스트와 결함 주입을 CI에 추가하는 일.
- 작업 절차를 스킬로 자동화하는 일.

---

## 알고 있는 한계

- H2 통합 테스트의 대부분은 `@Transactional`을 사용합니다. 그래서 요청이 테스트의 트랜잭션 안에서 실행됩니다. 이 테스트의 "거부한 요청은 데이터를 변경하지 않는다"는 단언은 실제 DB 롤백을 검증하지 않습니다. 이 단언은 "쓰기 전에 검증했다"는 것만 증명합니다. 실제 커밋 후의 상태로 실패를 검증하는 테스트는 PostgreSQL 테스트뿐입니다.
- 일반 통합 테스트는 H2를 사용합니다. H2의 SQL 방언은 운영 DB인 PostgreSQL과 다릅니다. 방언에 의존하는 쿼리는 PostgreSQL 테스트로 따로 검증합니다.
- 지각 일수는 달력 날짜로 계산합니다. 마감이 23:59이고 다음 날 00:01에 제출하면 지각 시간은 2분입니다. 그러나 감액율은 20%입니다. `LatePenaltyTest.penaltyCountsCalendarDaysNotElapsedHours`가 현재 동작을 고정합니다. 이 규칙은 다시 검토할 예정입니다.
- REST 기준에 맞지 않는 경로가 있습니다. 배포 순서 때문에 허용하고 있는 이전 HTTP 메서드도 있습니다.

---

## 파일 구성

```text
AGENTS.md, CLAUDE.md             에이전트 공통 규칙
.claude/hooks/                   규칙을 실행 전에 검사하는 훅
.agents/skills/                  작업별 절차
.github/workflows/e2e.yml        E2E 필수 검사

backend/
├── build.gradle                 PIT, jqwik 설정
├── scripts/fault-injection.sh   결함 주입 스크립트
└── src/main/java/com/layerstudio/backend/
    ├── submission/      제출과 검수 (Submission, LatePenalty, ReviewDecision, 서비스, 컨트롤러)
    ├── userquest/       과제 할당 상태(UserQuest), 마감 초과 HP 페널티
    ├── quest/           QuestReward, QuestTemplate
    ├── point/           포인트 원장(PointLedgerEntry, PointLedgerService), 소비자별 컨트롤러
    ├── shop/            구매 멱등성(ShopService), 효과 전략(service/effect)
    ├── like/            PUT으로 최종 상태를 지정하는 좋아요
    ├── file/            저장소 구현을 감추는 FileStorage 인터페이스
    ├── operationalreport/  운영 리포트와 커밋 후 알림
    ├── user/            User (잔액, EXP, HP 변경 메서드)
    └── global/          공통 응답 형식, ErrorCode, 전역 예외 처리

backend/src/test/java/com/layerstudio/backend/
├── architecture/    ArchUnit 구조 규칙
├── submission/      도메인 단위 테스트, 속성 기반 테스트, 동시 검수(PostgreSQL), 소유권, 흐름
├── shop/            멱등성과 동시성(PostgreSQL), 효과 레지스트리, 아이템과 구매 기록 단위 테스트
├── point/           원장 흐름, 월 경계 집계(PostgreSQL)
├── admin/           검수 관리 흐름(재검수 거부 포함)
├── auth/            동시 요청에서 페널티 1회 적용(PostgreSQL)
├── operationalreport/  리포트 조회 권한, 알림 결과 기록
├── global/error/    입력 오류에 500을 반환하지 않는지 검사
└── support/         CI에서 건너뛴 Docker 테스트를 실패로 처리하는 조건

frontend/
├── lib/             선생님 대시보드 계산, 구매 재시도의 멱등 키 보관 (각각 단위 테스트 포함)
└── e2e/             기능 목록(feature-map)과 핵심 흐름 Playwright 스펙

docs/
├── engineering/     불변식, 테스트 유효성, 테스트 전략
├── process/         AI 협업 워크플로
├── review/          리뷰 정책
└── decisions/       ADR-011 포인트 원장, ADR-006 PostgreSQL 검증, ADR 템플릿
```

문서에 있는 이슈 번호와 PR 번호는 비공개 저장소의 번호입니다.
`api-spec.md`, `domain-model.md` 같은 일부 문서도 비공개 저장소에만 있습니다.
