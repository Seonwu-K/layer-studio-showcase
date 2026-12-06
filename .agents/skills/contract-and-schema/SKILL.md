---
name: contract-and-schema
description: Change Layer Studio API contracts, error codes, enums, state transitions, or database migrations.
---

# contract-and-schema

- API 소비자가 사용하는 요청·응답·에러·권한은 `docs/engineering/api-spec.md`에서 확인합니다.
- 스키마 변경은 `docs/engineering/database.md`와 실제 Flyway migration을 함께 확인합니다.
- 상태 전이·정합성은 `docs/engineering/domain-model.md`의 관련 규칙과 대조합니다.
- 이미 적용한 마이그레이션은 수정하지 않습니다. 변경은 새 버전으로 추가합니다.
- 배포 순서·호환성에 영향을 주면 관련 ADR과 `docs/operations/deployment.md`도 갱신합니다.
