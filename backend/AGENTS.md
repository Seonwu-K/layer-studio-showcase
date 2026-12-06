---
paths:
  - "backend/**"
---

<!-- 위 frontmatter는 Claude Code용입니다. `.claude/rules/backend.md`가 이 파일을
     심볼릭 링크로 참조해서, backend/ 아래 파일을 열 때만 이 기준이 로드되게 합니다.
     Codex는 frontmatter를 무시하고 본문만 읽습니다. 규칙 원본은 이 파일 하나입니다. -->

# Backend Review Guidance

## Review Guidelines

- 공통 기준은 루트 `AGENTS.md`와 `docs/review/review-policy.md`를 따릅니다.
- API, 권한, error envelope는 `API-1`~`API-6`과 기존 계약 일관성을 확인합니다.
- 상태 변경은 `TX-1`~`TX-4`, `DOMAIN-1`~`DOMAIN-4` 기준으로 트랜잭션, 동시성, 계층 책임을 확인합니다.
- 테스트 변경 또는 회귀 위험은 `TEST-1`, `TEST-4`, `TEST-5`, `TEST-6`~`TEST-8`, `TEST-10`~`TEST-12`를 적용하고, 실제 P0/P1 위험만 보고합니다.
