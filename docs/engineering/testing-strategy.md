# Testing Strategy

## Backend

| 방식 | 대상 |
|---|---|
| 순수 단위 테스트 | 계산·상태 전이·의존성 없는 규칙 |
| Mockito | 협력 객체를 분리한 서비스 규칙 |
| H2 `@SpringBootTest` | 일반 JPQL·요청 검증·API 계약 |
| Postgres Testcontainers | SQL 방언·행 잠금·동시성·마이그레이션 등 실제 DB에 민감한 동작 |

Postgres 테스트의 공통 기반은 `AbstractPostgresIntegrationTest`입니다. H2만으로
Postgres의 null 파라미터 타입 추론·원자적 갱신·IDENTITY 동작을 보장할 수 없습니다(ADR-006).
권한·공통 error envelope는 API 통합 테스트에서 검증합니다.

공용 배선은 `backend/src/test/java/com/layerstudio/backend/support/`의 `TestLogin`,
`ArchiveScenario`를 재사용합니다. 시나리오의 의미를 보여주는 입력값은 테스트에 남깁니다.

## 불변식과 테스트 유효성

깨지면 안 되는 규칙은 [불변식](invariants.md)에 ID로 정의하고, 검증 테스트의 Javadoc에 그 ID를 적습니다.
테스트가 실제로 결함을 잡는지는 변이 테스트(`./gradlew pitest`), 결함 주입(`./scripts/fault-injection.sh`),
속성 기반 테스트(jqwik, `*Properties`)로 확인합니다. 대상·결과·해석 범위는 [테스트 유효성](test-effectiveness.md)에 있습니다.

## 아키텍처 규칙

계층 의존 방향·컨트롤러 책임·포인트 원장 진입점 같은 구조 규칙은 `architecture/ArchitectureRulesTest`(ArchUnit)가
`./gradlew build`에서 검사합니다. 구조에 대한 새 규칙은 문서에 문장으로 적기 전에 이 클래스의 검사로 먼저 추가합니다.
기존 코드가 어기는 규칙은 완화하거나 일괄 예외로 덮지 않고, 위반을 고치거나 규칙 도입을 보류합니다.

## Docker와 CI

`DockerAvailableCondition`은 로컬에서 Docker를 사용할 수 없으면 Postgres 테스트를 건너뜁니다.
건너뜀은 통과가 아닙니다. 해당 경로를 변경했으면 미검증 범위와 이유를 PR에 적습니다.
CI는 `REQUIRE_DOCKER_TESTS=true`로 건너뜀 대신 실패하며, `./gradlew build`에 테스트가 포함됩니다.
CI 계약은 `docs/process/ci-cd.md`를 참고합니다.

Docker CLI가 정상이어도 Testcontainers의 API 협상이 실패할 수 있습니다(후속 작업 #159). 이때 실제 Postgres로
별도 검증했다면 사용한 DB 버전·실행 방법·검증 범위를 PR에 남기며, Testcontainers 성공으로 보고하지 않습니다.

## Frontend

`npm run test`는 `frontend/lib/**/*.test.ts`를 Node 내장 test runner로 실행합니다.
DOM에 묶인 컴포넌트의 순수 규칙은 `lib/`에서 검증합니다. 시간대에 의존하는 테스트는 `TZ`를 고정합니다.
실제 로그인·업로드·검수 등 화면 흐름 검증이 필요한 경우에는 브라우저 확인 범위를 별도로 명시합니다.

`npm run e2e`는 Playwright(Chromium)로 `frontend/e2e/**/*.spec.ts`를 실행합니다. 백엔드(`bootRun`, H2 시드)와
프론트(build 후 start)를 직접 띄우고, 로컬에서는 실행 중인 8080·3000 서버를 재사용합니다.
스펙은 시드 학생의 잔액을 공유하므로 worker 1개로 순차 실행하며, 실패 시 trace·스크린샷·영상과 HTML 리포트를 남깁니다.
사용자 기능 목록과 자동 검증 여부의 기준은 `frontend/e2e/feature-map.ts`입니다. 스펙을 추가·삭제하면 `specs`를 함께 갱신하고,
`npm run feature-map`으로 미검증 목록을, `npm run test:feature-map`으로 맵과 스펙 파일의 어긋남을 확인합니다.

## 결과 기록

검증을 요청받으면 변경 동작에 맞는 최소 범위를 선택하고 성공·실패·경계·권한 사례를 확인합니다.
테스트 수와 실행 시간은 해당 PR의 실행 결과로 남깁니다. 문서에 현재 총계를 복제하지 않습니다.
