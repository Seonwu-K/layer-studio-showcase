---
name: documentation
description: Edit Layer Studio documentation, ADRs, agent instructions, or document links.
---

# documentation

- `docs/README.md`에서 관련 기준 문서를 찾고 해당 내용만 읽습니다.
- 현재 코드·설정과 일치하는 계약·절차를 유지합니다. 과거 결정은 ADR의 상태와 후속 결정으로 구분합니다.
- 미완료 작업은 GitHub 이슈, 구현·검증 경위는 PR에 기록합니다. 로컬 로드맵과 작업 로그를 추가하지 않습니다.
- 이동·삭제할 문서의 고유 규칙을 먼저 기준 문서에 통합하고 인덱스·링크·심볼릭 링크를 함께 갱신합니다.
- 문서만 바꾼 경우 링크·삭제 경로 참조·diff를 확인합니다. 코드 테스트는 문서 검증을 대신하지 않습니다.
