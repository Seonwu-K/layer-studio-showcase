# ADR-006: Dialect에 민감한 통합 테스트는 Testcontainers Postgres로 전환

## Status

Accepted

## Context

배포 환경(Postgres)에서 `GET /api/gallery`, `GET /api/archives`가 항상 500 에러
(`ERROR: function lower(bytea) does not exist`)로 실패하는 장애가 있었다. 로컬/CI는 전부
H2로 테스트를 돌리고 있었는데, H2는 JPQL의 `:search is null or ...` 같은 nullable 파라미터
비교에서 타입 추론에 관대해서 그대로 통과했고, 실제 Postgres는 파라미터 타입을 추론하지 못해
`bytea`로 잘못 바인딩하면서 에러를 냈다(자세한 경위는 `docs/operations/troubleshooting.md`
"Postgres-only 500 in Gallery / Archive Search" 참고).

이 사고의 핵심 문제는 버그 자체보다 **H2 기반 테스트 스위트가 이 클래스의 dialect 차이 버그를
구조적으로 탐지할 수 없었다는 점**이다. 79개 이상의 테스트가 전부 통과한 상태로 머지·배포됐고,
문제는 실제 배포 환경에서 사용자가 겪은 뒤에야 발견됐다. 같은 패턴(nullable 파라미터를 JPQL
`is null or ...`로 비교하는 검색/필터 쿼리)은 앞으로도 재사용될 가능성이 높아, 재발 방지 장치가
필요했다.

## Decision

- Repository 레벨의 원시 JPQL 쿼리(특히 검색/필터처럼 nullable 파라미터나 `concat`/`lower` 같은
  dialect별 함수를 쓰는 쿼리)를 검증하는 통합 테스트는 H2 대신 **Testcontainers로 띄운 실제
  Postgres 컨테이너** 위에서 실행한다.
- 전체 테스트 스위트를 일괄 전환하지는 않는다. H2는 여전히 빠르고(밀리초 단위 기동), 외부 의존성이
  없고(Docker 불필요), 대부분의 서비스/컨트롤러 레벨 테스트에는 dialect 차이가 문제가 되지 않기
  때문이다. Testcontainers는 dialect에 실제로 민감한 대상(현재는 검색 쿼리가 있는
  `GalleryIntegrationTest`, `ArchiveIntegrationTest`)에만 선택적으로 적용한다.
- 공통 설정은 `com.layerstudio.backend.support.AbstractPostgresIntegrationTest` 추상 클래스로
  묶는다. `@Testcontainers` + `@Container` + `@ServiceConnection`(Spring Boot 3.1+ 공식 지원)으로
  datasource를 자동 연결하고, `data.sql`이 Postgres에서도 실행되도록
  `spring.sql.init.mode=always`를 테스트 프로퍼티로 override한다(기본값 `embedded`는 H2 같은
  내장 DB에서만 실행됨).
- 이후 새로운 검색/필터 쿼리나 raw SQL 함수를 쓰는 리포지토리 테스트를 추가할 때는, dialect
  민감도를 먼저 판단해서 필요하면 이 base class를 상속하는 것을 기본 체크리스트 항목으로 삼는다.

## Consequences

장점:

- 이번에 실제로 발생한 H2/Postgres dialect 차이 버그를, 다음번엔 프로덕션이 아니라 CI(머지 전)에서
  잡을 수 있다.
- `@ServiceConnection` 기반이라 datasource 프로퍼티를 수동으로 오버라이드하지 않아도 되고, 테스트
  코드 변경 폭이 작다(어노테이션과 상속 관계만 추가).
- 전체 스위트가 아니라 필요한 곳만 골라 적용해서, H2의 빠른 피드백 루프를 대부분 유지한다.

단점:

- Testcontainers를 쓰는 테스트 클래스는 Docker가 반드시 있어야 실행 가능하다. Docker가 없는
  환경(일부 제한된 샌드박스 등)에서는 이 테스트만 로컬에서 검증할 수 없고, CI(GitHub Actions
  `ubuntu-latest`, Docker 기본 탑재)에서 최종 확인해야 한다.
- 컨테이너 기동 비용(수 초)만큼 해당 테스트 클래스의 실행 시간이 H2 대비 늘어난다.
- Postgres 컨테이너에서도 `data.sql`이 실행되도록 `spring.sql.init.mode=always`를 강제해야
  했는데, 이건 H2와 Postgres가 항상 같은 시드 데이터로 시작한다는 전제가 깨지면(예: Postgres
  전용 문법이 `data.sql`에 섞이면) 새로운 실패 지점이 될 수 있어 계속 주의가 필요하다.
