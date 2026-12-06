---
name: operations
description: Change Layer Studio deployment, CI workflows, Docker, AWS configuration, or monitoring.
---

# operations

- 배포 경로·설정은 `docs/operations/deployment.md`, workflow는 `docs/process/ci-cd.md`를 확인합니다.
- Docker·nginx·SSM 스크립트·모니터링은 해당 `infra/*/README.md`에서 실제 절차를 읽습니다.
- DB 복원은 `docs/operations/backup-restore-runbook.md`, 인스턴스 복구는 `disaster-recovery-runbook.md`를 사용합니다.
- S3·CloudFront는 `docs/operations/s3-checklist.md`, 백업·관측 설계 이유는 ADR-009·010을 참고합니다.
- 이미지 최적화 계획은 GitHub #76에서 관리합니다.
- 운영 명령을 문서에 넣을 때는 대상 환경, 의존 서비스 영향, 실패·복구 경로를 명시합니다.
