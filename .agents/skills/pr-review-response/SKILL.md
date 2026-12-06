---
name: pr-review-response
description: Use when a PR has review feedback to process — auditing which findings are handled, deciding whether each belongs in the current PR or a new one, applying fixes, and re-requesting review. Covers Codex GitHub review comments on Layer Studio PRs. Review criteria are in docs/review/review-policy.md.
---

# PR Review Response

리뷰가 달린 PR을 처리하는 절차입니다. 핵심은 두 가지입니다.

1. **누락 없이 대조한다** — 처리한 것과 안 한 것을 매번 전수 확인합니다.
2. **범위를 판단한다** — 이 PR에서 고칠 것인지, 새 PR로 뺄 것인지 먼저 정합니다.

## 1. 전체 리뷰를 나열해서 대조한다

"마지막으로 확인한 시각 이후"로 필터링하지 않습니다. 실제로 그 방식 때문에 리뷰 2건을
못 보고 머지한 적이 있습니다(PR #55). 시각 필터는 경계에서 조용히 실패합니다.

**두 곳을 모두 봐야 합니다.** GitHub는 인라인 코멘트와 리뷰 본문을 별도 endpoint로
제공하고, 리뷰어에 따라 본문에만 지적을 남기기도 합니다. 한쪽만 보면 미처리가 남아 있어도
"0건"으로 판단하게 됩니다.

**본문을 자르지 않습니다.** `.body[0:600]` 같은 절단은 뒤쪽에 적힌 finding을 통째로
숨깁니다. 분류할 때는 전체 본문을 읽고, 길이 제한은 보고용 출력에만 씁니다.

```bash
OWNER_REPO=<owner>/<repo>; PR=<번호>

# 1) 인라인 코멘트 (파일·라인에 붙는 finding)
gh api repos/$OWNER_REPO/pulls/$PR/comments --paginate \
  --jq '.[]|"=== \(.path):\(.line // .original_line) [\(.created_at)] ===\n\(.body)\n"'

# 2) 리뷰 본문 (요약·총평에 섞여 들어오는 finding)
gh api repos/$OWNER_REPO/pulls/$PR/reviews --paginate \
  --jq '.[]|select(.body != "")|"=== review by \(.user.login) [\(.submitted_at)] ===\n\(.body)\n"'

# 3) PR 코멘트 (리뷰가 아닌 일반 코멘트로 지적이 오는 경우)
gh api repos/$OWNER_REPO/issues/$PR/comments --paginate \
  --jq '.[]|"=== comment by \(.user.login) [\(.created_at)] ===\n\(.body)\n"'
```

출력이 길면 제목 줄만 뽑아 목록으로 만들되, **목록을 만든 근거는 전체 본문**이어야 합니다.

전부 나열한 뒤 각 건을 `처리함 / 미처리 / 이미 다른 커밋에서 해결됨` 중 하나로 분류하고,
분류 결과를 그대로 보고합니다. 이미 해결된 건은 어느 커밋에서 해결됐는지 함께 적습니다.

## 2. 각 finding의 범위를 판단한다

| 판단 | 기준 | 행동 |
| --- | --- | --- |
| **이 PR에서 처리** | PR이 건드린 파일·주제와 직접 이어짐. PR이 도입한 코드의 결함이거나, PR의 목적을 달성하려면 필요한 것 | 수정 후 재리뷰 요청 |
| **새 PR로 분리** | 이 PR과 무관한 기존 코드의 문제, 또는 별도 결정·설계가 필요한 것 | 새 브랜치·PR을 만들고, 원 PR에 "왜 분리했는지 + 새 PR 번호"를 남김 |

애매하면 "이 PR을 되돌리면 이 문제도 같이 사라지는가"로 판단합니다. 사라지면 이 PR 소관입니다.

이미 머지된 PR의 미처리 finding은 선택지가 없습니다 — 새 PR로 처리하고, 왜 놓쳤는지와
재발 방지책을 PR 본문에 남깁니다.

## 3. 수정하고 검증한다

- 지적된 형태 하나만 고치지 말고 **같은 종류의 입력을 모아 케이스 표로 검증**합니다.
  차단/통과 양쪽을 다 넣습니다. 통과해야 하는 케이스가 없으면 오탐을 못 잡습니다.
- 이전 라운드에서 고친 것들을 **회귀 케이스로 함께 돌립니다.** 뒤 라운드 수정이 앞 수정을
  되돌리는 일이 실제로 있었습니다.
- 같은 지적이 라운드를 거듭해 계속 나오면 개별 대응을 멈추고 **설계를 의심**합니다.
  열거해야 할 형태가 끝나지 않는다면 denylist가 아니라 whitelist로 뒤집을 때입니다.

## 4. 응답 코멘트를 남긴다

지적별로 무엇을 어떻게 고쳤는지, 검증은 어떻게 했는지 씁니다. 반박할 근거가 있으면
반박하되 근거를 제시합니다. 마지막 줄은 항상 `@codex review`입니다(재리뷰 트리거).

새 PR로 분리한 건은 원 PR 코멘트에 분리 사유와 새 PR 번호를 남겨 추적이 끊기지 않게 합니다.

## 5. 머지 전 최종 확인

0. **재리뷰가 끝났는지 먼저 확인합니다.** `@codex review`는 비동기라, 요청 직후 대조하면
   아직 도착하지 않은 finding을 "0건"으로 오판합니다. 요청 시각 이후 새 review가 생성됐는지
   확인하고, 안 왔으면 기다립니다.

   **작성자를 확인해야 합니다.** 사람이나 다른 bot이 먼저 리뷰를 남기면 개수만 세는
   조건은 그걸 Codex 응답으로 착각합니다.

   ```bash
   gh api repos/$OWNER_REPO/pulls/$PR/reviews --paginate --jq \
     "[.[]|select(.user.login|test(\"codex\"))|select(.submitted_at > \"<재리뷰 요청 시각>\")]|length"
   ```

   지적이 없으면 리뷰 대신 요청 코멘트에 👍 reaction만 달릴 수 있습니다. 이때도 reaction을
   남긴 주체가 Codex인지 확인합니다.

   ```bash
   gh api repos/$OWNER_REPO/issues/comments/<요청 코멘트 ID>/reactions \
     --jq '.[]|"\(.content) by \(.user.login)"'
   ```

   그래도 안 오면 무한정 기다리지 말고 **"재리뷰 미도착" 상태임을 명시하고** 판단합니다.
   조용히 "지적 0건"으로 처리하지 않습니다.

1. 1번의 전수 대조를 **다시** 실행해 미처리가 0건인지 확인 (인라인 + 리뷰 본문 + PR 코멘트 전부)
2. CI가 실제로 실행됐고 통과했는지 확인 (`gh pr checks <PR>`)
   - 필수 체크가 `paths` 필터 때문에 아예 생성되지 않는 경우가 있습니다. 체크 목록이
     비어 있으면 통과가 아니라 **미실행**입니다.
3. `gh pr view <PR> --json mergeable`이 `MERGEABLE`이어도 실제 충돌이 있을 수 있습니다.
   스택 PR이나 base가 앞서간 경우 로컬 시험 머지로 확인합니다.
4. **사람 승인이 있는지 확인합니다.** `docs/process/git-workflow.md`는 최소 1회의 사람 리뷰를
   요구합니다. Codex 리뷰는 이 요건을 대신하지 못합니다. 운영 배포는 `develop` → `main` 릴리스 PR
   머지 후 Backend CI가 성공했을 때 진행됩니다.

   ```bash
   gh api repos/$OWNER_REPO/pulls/$PR/reviews --paginate \
     --jq '[.[]|select(.user.login|test("codex")|not)|"\(.user.login) \(.state)"]'
   ```

   GitHub 리뷰가 없다면 **사용자가 이 PR을 머지하라고 명시적으로 지시했는지**로 대신하고,
   무엇을 근거로 머지했는지 보고에 남깁니다. 둘 다 없으면 머지하지 않고 확인을 요청합니다.

## 관련 문서

- 리뷰 기준 자체: `docs/review/review-policy.md`, 경로별 `AGENTS.md`
- 리뷰 봇 설정: `docs/review/codex-github-setup.md`
- 브랜치·PR 규칙: `docs/process/git-workflow.md`
