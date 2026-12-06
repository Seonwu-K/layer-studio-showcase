# AGENTS.md

Layer Studio는 Next.js 프론트엔드와 Spring Boot 백엔드를 가진 MVP 모노레포입니다.

## Map

- `frontend`: 사용자·관리자 UI, `backend`: API와 도메인
- 문서 인덱스: `docs/README.md`. 작업과 관련된 문서의 해당 절만 읽습니다.
- 작업별 절차: `.agents/skills/`의 계약·스키마, 운영, 문서, PR 피드백 처리 스킬. 사고 기록은 문서 인덱스에서 찾습니다.

| 작업 | 관련 기준 |
|---|---|
| 백엔드 구현 | `docs/engineering/backend.md`; 계약 변경 시 API·도메인·DB의 해당 절 |
| 프론트 구현 | `docs/engineering/frontend.md`; 에셋 변경 시 `asset-pipeline.md` |
| 실행·검증 명령 | 해당 앱의 `README.md`, 검증 계층은 `testing-strategy.md` |
| 리뷰 설정·기준 | `docs/review/codex-github-setup.md`, `review-policy.md` |
| 포인트·보상·상태 전이·권한·동시성 변경 | `docs/engineering/invariants.md`, `docs/process/ai-workflow.md`의 핵심 등급 |

스킬을 삭제·통합할 때 `.claude/skills/`의 링크도 갱신합니다. 도구 공통 사용법은 전역 스킬에서 관리합니다.

## Core Rules

- 작은 브랜치와 PR을 유지하고 `main`에 직접 push하지 않습니다. 머지·릴리스 규칙은 `docs/process/git-workflow.md`를 따릅니다.
- 도메인 로직은 controller에 두지 않고 API 응답·예외는 공통 envelope를 유지합니다.
- 이미지 업로드는 파일 API로 처리하고 도메인 API에는 업로드된 URL을 전달합니다.
- API·DB·배포·워크플로우 계약이 바뀌면 해당 기준 문서를 함께 갱신합니다.
- 비밀값, `.env`, API key, production secret은 커밋하거나 출력하지 않습니다.
- 테스트를 삭제해서 CI를 통과시키지 않습니다. 건너뛴 테스트는 검증되지 않은 것으로 보고합니다.
- 미완료 작업과 진행 상태는 GitHub 이슈, 구현·검증 경위는 PR, 장기 설계 결정은 ADR에 기록합니다.
- 재발 방지에 필요한 운영 사고만 `memory/failures/`에 남기며, 일상 작업 로그를 추가하지 않습니다.

## Review Guidelines

- `docs/review/review-policy.md`의 `CORE-1`~`CORE-8`과 변경 경로에 해당하는 기준만 적용합니다.
- 재현 가능한 P0/P1 위험만 finding으로 보고하고 파일/라인, 영향, 수정 방향, 체크리스트 ID를 남깁니다. 불변식(`docs/engineering/invariants.md`)을 깨뜨리면 불변식 ID도 적습니다.
- merge를 막지 않는 `TEST-GAP`, `DESIGN-CONCERN`은 finding과 구분해 review 끝에 각각 최대 3개까지 적습니다.
- finding과 summary는 한국어로 작성하며 코드 식별자·경로·API 값은 원문을 유지합니다.
- 첫 finding 뒤에도 diff 전체를 검토해 독립적인 모든 P0/P1을 함께 보고합니다.
- 더 깊은 디렉터리의 `AGENTS.md`가 우선이며, 그다음 이 문서, `docs`, `README.md` 순서로 적용합니다.
