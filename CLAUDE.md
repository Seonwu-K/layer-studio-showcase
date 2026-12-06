@AGENTS.md

# Claude Code

공통 규칙은 위 import에서 읽습니다. 경로별 지침은 `.claude/rules/`, 작업별 절차는
`.claude/skills/`가 필요할 때 로드합니다.

스킬 원본은 `.agents/skills/<name>/SKILL.md`입니다. Claude에서는 같은 원본을 심볼릭 링크로 사용합니다.

```bash
ln -s "../../.agents/skills/<name>" ".claude/skills/<name>"
```

`.claude/settings.json`의 훅은 위험한 명령과 비밀값 노출을 검사합니다. 훅에 막힌 경우
원인을 확인하고, 우회가 필요하면 차단된 작업과 이유를 사용자에게 설명합니다.
