#!/usr/bin/env python3
"""AGENTS.md의 하드 규칙 중 "반드시" 지켜져야 하는 것만 실제로 강제하는 PreToolUse 훅.

CLAUDE.md나 AGENTS.md에 적힌 규칙은 컨텍스트일 뿐이라 지켜진다는 보장이 없다. 어겼을 때
되돌리기 어려운 것(공유 브랜치 오염, 비밀값 노출, 테스트 삭제)만 여기서 막는다.
나머지는 문서에 두는 게 맞다 — 훅이 늘어날수록 정상 작업이 걸리는 오탐도 늘어난다.

차단 방식은 exit code 2 + stderr다. stderr 내용이 Claude에게 전달돼서, 왜 막혔고 대신
무엇을 해야 하는지 알 수 있다.

명령 판정은 문자열 매칭이 아니라 셸 토큰 기준이다. 처음에는 따옴표 구간을 통째로 지워서
"문서에 인용된 명령"을 걸러냈는데, 셸의 따옴표는 실행되지 않는 텍스트가 아니라 하나의
인자를 묶는 장치라서 `git push origin "main"` 같은 진짜 명령까지 함께 빠져나갔다(Codex 리뷰).
지금은 토큰으로 쪼갠 뒤 **명령 위치**에 있는 것만 명령으로 취급한다. 인용문은 다른 명령의
인자 토큰 하나로 남으므로 명령 위치에 오지 않는다.
"""

import json
import os
import re
import shlex
import sys

PROTECTED_BRANCH = "main"
SHELL_OPERATORS = ("&&", "||", ";", "|", "&")
TEST_PATH_PATTERN = re.compile(r"src/test/|\.test\.(ts|tsx|js|mjs|cjs)$")


def block(message):
    print(message, file=sys.stderr)
    sys.exit(2)


def is_secret_file(path):
    name = os.path.basename(path.strip("'\""))
    return name.startswith(".env") and not name.endswith(".example")


def secret_targets(token):
    """토큰 하나에서 비밀값 파일로 볼 수 있는 경로를 모두 뽑는다.

    `printf x > .env`는 `.env`가 토큰 자체지만, `printf x>.env`는 shlex가
    `x>.env`를 토큰 하나로 만든다. 앞쪽 기호만 떼서는 후자를 못 잡는다(Codex 리뷰).
    """
    parts = [token.lstrip("<>&")]

    # 토큰 내부의 `>`를 리다이렉션으로 보는 건 **공백이 없는 토큰**일 때만이다.
    # shlex가 공백을 품은 토큰을 만드는 경우는 따옴표로 묶인 인자뿐인데, 그건
    # 리다이렉션이 아니라 데이터다. 이 구분을 안 하면 커밋 메시지나 PR 본문에
    # `printf x>.env` 같은 예시를 적는 것만으로 차단된다(실제로 그렇게 막혔다).
    if not re.search(r"\s", token):
        parts += re.split(r"[<>]+", token)[1:]

    return [p for p in parts if p and is_secret_file(p)]


def remove_heredoc_bodies(command):
    """heredoc **본문만** 제거한다. 선언이 있는 줄의 나머지는 남긴다.

    처음에는 선언부터 종료 표시까지를 통째로 지웠는데, 그러면 같은 줄에 붙은
    리다이렉션까지 사라져서 `cat <<EOF > .env.production`이 `cat` 하나로 줄어
    통과했다(Codex 리뷰). 본문은 표준입력 데이터라 명령이 아니지만, 선언 줄의
    리다이렉션은 실제로 파일을 덮어쓴다.

    종료 표시를 못 찾으면 아무것도 지우지 않는다. 인용문 안의 `<< 무언가`를
    heredoc으로 잘못 읽고 뒤쪽 명령을 통째로 날리는 쪽이 훨씬 위험하다.
    """
    lines = command.split("\n")
    kept, index = [], 0

    while index < len(lines):
        line = lines[index]
        kept.append(line)

        match = re.search(r"<<-?\s*(['\"]?)(\w+)\1", line)
        if match:
            terminator = match.group(2)
            end = next(
                (j for j in range(index + 1, len(lines)) if lines[j].strip() == terminator),
                None,
            )
            if end is not None:
                index = end

        index += 1

    return "\n".join(kept)


def split_on_separators(text):
    """따옴표 밖의 명령 구분자에서 끊는다.

    **줄바꿈도 셸의 명령 구분자다.** 이걸 빠뜨려서 `echo x` 다음 줄에 `git push origin main`을
    두면 그냥 통과했다(Codex 리뷰). 따옴표 상태를 추적하며 직접 훑는 이유는, 인용문 안의
    줄바꿈이나 `|`를 명령 경계로 오해하면 안 되기 때문이다.
    """
    segments, buffer, quote, i = [], [], None, 0

    while i < len(text):
        char = text[i]

        if quote:
            buffer.append(char)
            if char == quote:
                quote = None
            elif char == "\\" and quote == '"' and i + 1 < len(text):
                buffer.append(text[i + 1])
                i += 1
            i += 1
            continue

        if char in ("'", '"'):
            quote = char
            buffer.append(char)
            i += 1
            continue

        if char == "\\" and i + 1 < len(text):
            buffer.extend((char, text[i + 1]))
            i += 2
            continue

        if text[i:i + 2] in ("&&", "||"):
            segments.append("".join(buffer))
            buffer = []
            i += 2
            continue

        if char in ("\n", ";", "|", "&"):
            segments.append("".join(buffer))
            buffer = []
            i += 1
            continue

        buffer.append(char)
        i += 1

    segments.append("".join(buffer))
    return [s for s in (seg.strip() for seg in segments) if s]


def command_segments(command):
    """명령을 구간별 토큰 리스트로 쪼갠다. 하나라도 파싱에 실패하면 None."""
    segments = []

    for raw in split_on_separators(remove_heredoc_bodies(command)):
        try:
            tokens = shlex.split(raw, posix=True)
        except ValueError:
            return None
        if tokens:
            segments.append(tokens)

    return segments


GIT_VALUE_OPTIONS = {
    "-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env",
}


def git_subcommand(tokens):
    """`git`의 전역 옵션을 걷어내고 실제 subcommand와 그 인자를 돌려준다.

    `git -C <path> push origin main`처럼 전역 옵션이 앞에 붙으면 subcommand가 두 번째
    토큰이 아니다. 그냥 `tokens[1] == "push"`로 보면 이 흔한 형태가 통과한다(Codex 리뷰).
    """
    index = 1
    while index < len(tokens):
        token = tokens[index]
        if not token.startswith("-"):
            return token, tokens[index + 1:]
        index += 2 if token in GIT_VALUE_OPTIONS else 1

    return None, []


SYMBOLIC_REFS = {"HEAD", "@"}


def is_concrete_refspec(spec):
    """이 refspec이 어느 브랜치로 가는지 **명령만 보고 확정할 수 있는가**.

    `HEAD`는 현재 브랜치에, `refs/heads/*:refs/heads/*` 같은 wildcard는 main을 포함하는
    모든 브랜치에 걸린다(Codex 리뷰). 정규화 결과가 문자열 `main`과 다르다는 것만으로는
    "보호 브랜치를 가리키지 않는다"가 증명되지 않으므로, 이런 형태는 승인하지 않는다.
    """
    destination = spec.lstrip("+").split(":")[-1]

    if "*" in spec:
        return False

    # `$BRANCH`나 `${BRANCH}`는 셸/`env -S`가 실행 시점에 확장하므로 어느 브랜치로
    # 가는지 명령만 봐서는 알 수 없다. 확장 결과가 `main`일 수 있다(Codex 리뷰).
    if "$" in spec:
        return False

    return refspec_target(spec) not in SYMBOLIC_REFS and destination != ""


def refspec_target(spec):
    """refspec의 목적지 ref를 브랜치 이름으로 정규화한다.

    `HEAD:refs/heads/main`이나 삭제용 `:refs/heads/main`은 실제로 main을 갱신하는데,
    문자열 "main"과만 비교하면 놓친다(Codex 리뷰). 강제 갱신 표시 `+`도 떼어낸다.
    """
    destination = spec.lstrip("+").split(":")[-1]
    for prefix in ("refs/heads/", "heads/"):
        if destination.startswith(prefix):
            return destination[len(prefix):]

    return destination


PUSH_ALL_OPTIONS = {"--all", "--branches", "--mirror"}


def pushes_to_protected(args):
    """`git push`가 보호 브랜치를 건드릴 **가능성이 없다는 것이 증명될 때만** 통과시킨다.

    원래는 "main으로 가는 형태"를 하나씩 찾아 막았는데, 그 목록이 끝나지 않았다. 옵션,
    전역 옵션, refspec 표기, upstream, 환경변수 접두사까지 Codex 리뷰에서만 다섯 라운드에
    걸쳐 우회가 나왔다. 임의의 셸 명령에서 "안전한 형태"를 열거하는 쪽이 훨씬 짧다.

    통과 조건은 하나다: **명시적 refspec이 있고, 그중 어느 것도 보호 브랜치를 가리키지
    않는다.** refspec을 생략하면 upstream을 따라가므로 어디로 가는지 명령만 봐서는 모른다.
    그래서 현재 브랜치를 조회하지 않는다 — 어느 저장소의 현재 브랜치인지(`-C`) 같은 문제가
    통째로 사라진다.
    """
    if any(arg in PUSH_ALL_OPTIONS for arg in args):
        return True

    positional = [a for a in args if not a.startswith("-")]
    refspecs = positional[1:]

    if not refspecs:
        return True

    if not all(is_concrete_refspec(spec) for spec in refspecs):
        return True

    return any(refspec_target(spec) == PROTECTED_BRANCH for spec in refspecs)


ENV_VALUE_OPTIONS = {"-u", "--unset", "-C", "--chdir"}
ENV_FLAG_OPTIONS = {"-i", "--ignore-environment", "-0", "--null", "-v", "--debug"}
SPLIT_STRING_LONG = "--split-string"


def split_command_string(payload):
    """`env -S`가 받은 명령 문자열을 다시 토큰으로 쪼갠다.

    파싱이 안 되면 그 안에 무엇이 있는지 알 수 없으므로 통과시키지 않는다.
    """
    # GNU `env -S`는 `${VAR}` 확장과 `\_`(인자 구분), `\t` 등 자체 escape 규칙을 갖는다.
    # shlex는 그중 무엇도 재현하지 않으므로, 이런 문자가 있으면 확장 결과를 알 수 없다.
    # 실제로 `CMD=git env -S '${CMD} push origin main'`이 그렇게 빠져나갔다(Codex 리뷰).
    # GNU 규칙을 흉내 내는 대신, 확인 불가능한 payload는 통과시키지 않는다.
    if "$" in payload or "\\" in payload:
        block(
            "`env -S` 값에 변수 확장이나 escape가 들어 있어 차단됐습니다. GNU `env -S`의 "
            "확장 규칙을 이 훅이 재현하지 않아 무엇이 실행되는지 확인할 수 없습니다.\n"
            "확장 없이 명령을 그대로 쓰거나, 나눠서 실행하세요."
        )

    try:
        return shlex.split(payload, posix=True)
    except ValueError:
        block(
            "`env -S`에 넘긴 명령 문자열을 파싱할 수 없어 차단됐습니다"
            "(무엇이 실행되는지 확인할 수 없습니다).\n"
            "명령을 나눠서 실행하세요."
        )


def unwrap_command(tokens):
    """실제로 실행되는 명령이 나올 때까지 껍데기를 벗긴다.

    `NAME=value cmd`는 물론이고 `env NAME=value cmd`도 표준적인 환경변수 주입 형태다.
    첫 토큰이 직접 `NAME=value`인 경우만 걷어내면 `env`로 감싼 형태가 그대로 통과한다
    (Codex 리뷰).
    """
    while tokens:
        if re.match(r"^[A-Za-z_][A-Za-z0-9_]*=", tokens[0]):
            tokens = tokens[1:]
            continue

        if tokens[0] == "env":
            tokens = tokens[1:]
            while tokens and tokens[0].startswith("-"):
                option = tokens[0]

                # `-S`/`--split-string`의 값은 버릴 옵션 값이 아니라 **명령 문자열 자체**다.
                # 그냥 건너뛰면 `env -S 'git push origin main'`이 빈 토큰만 남기고 통과한다.
                name, _, inline_value = option.partition("=")

                # GNU 옵션 파서는 유일하게 식별되는 긴 옵션 축약을 허용한다(`--split`,
                # `--split-s` 등). 축약형을 빠뜨려서 `--split='git push origin main'`이
                # 알 수 없는 옵션으로 버려졌다(Codex 리뷰).
                is_split = name in ("-S", SPLIT_STRING_LONG) or (
                    name.startswith("--s") and SPLIT_STRING_LONG.startswith(name)
                )

                # 분할해 넣은 토큰 앞에 또 다른 env 옵션이 올 수 있으므로(`-S '-i cmd'`)
                # break가 아니라 continue로 옵션 파서를 다시 태운다.
                if is_split:
                    if inline_value or "=" in option:
                        tokens = split_command_string(inline_value) + tokens[1:]
                    else:
                        tokens = split_command_string(tokens[1] if len(tokens) > 1 else "") + tokens[2:]
                    continue

                # `-S'cmd'`처럼 붙여 쓰면 shlex가 `-Scmd`를 토큰 하나로 만든다.
                if option.startswith("-S") and len(option) > 2:
                    tokens = split_command_string(option[2:]) + tokens[1:]
                    continue

                if name in ENV_VALUE_OPTIONS:
                    tokens = tokens[1:] if "=" in option else tokens[2:]
                    continue
                if name in ENV_FLAG_OPTIONS or name in ("--help", "--version"):
                    tokens = tokens[1:]
                    continue

                # 해석하지 못한 옵션은 무엇을 하는지 알 수 없다. 버리면 그 옵션이
                # 감춘 명령까지 함께 사라진다.
                block(
                    f"`env {option}`은 이 훅이 해석하지 못하는 옵션이라 차단됐습니다"
                    "(뒤에 어떤 명령이 실행되는지 확인할 수 없습니다).\n"
                    "`env` 없이 명령을 직접 실행하세요."
                )
            continue

        return tokens

    return tokens


def check_bash(raw_command):
    segments = command_segments(raw_command)

    if segments is None:
        # 따옴표가 안 맞아 파싱이 안 되는 명령은 판정할 수 없다. 위험 신호가 보이면 막는다.
        if re.search(r"\bgit\s+push\b.*\b%s\b" % PROTECTED_BRANCH, raw_command):
            block(f"명령을 파싱할 수 없고 `{PROTECTED_BRANCH}` push로 보입니다. 명령을 나눠서 실행하세요.")
        return

    for tokens in segments:
        secret = next((s for token in tokens for s in secret_targets(token)), None)
        if secret:
            # 비밀값 파일은 쓰기뿐 아니라 출력도 금지다(AGENTS.md: 커밋하거나 출력하지 않습니다).
            block(
                f"`{secret}`는 비밀값 파일이라 이 명령이 차단됐습니다"
                "(AGENTS.md Core Rules: 커밋하거나 출력하지 않습니다).\n"
                "설정 예시가 필요하면 `.env.backend.example` 쪽을 다루세요."
            )

        tokens = unwrap_command(tokens)
        if not tokens:
            continue

        head = tokens[0]
        rest = tokens[1:]

        subcommand, subargs = git_subcommand(tokens) if head == "git" else (None, [])

        if subcommand == "push" and pushes_to_protected(subargs):
            block(
                f"이 push가 `{PROTECTED_BRANCH}`를 건드리지 않는다는 것이 명령만으로 확인되지 "
                "않아 차단됐습니다(AGENTS.md Core Rules).\n"
                "대상 브랜치를 명시하면 통과합니다: `git push origin <branch>`.\n"
                "사용자가 명시적으로 요구한 예외라면, 사용자가 직접 `! git push ...`로 "
                "실행하게 안내하세요."
            )

        is_removal = head == "rm" or subcommand == "rm"
        removal_args = subargs if subcommand == "rm" else rest
        if is_removal and any(TEST_PATH_PATTERN.search(a) for a in removal_args if not a.startswith("-")):
            block(
                "테스트 파일 삭제가 차단됐습니다. 테스트를 삭제해서 CI를 통과시키지 않습니다"
                "(AGENTS.md Core Rules).\n"
                "테스트가 정말로 폐기 대상이라면 왜 의미가 없어졌는지 먼저 설명하고 사용자 확인을 받으세요."
            )


def check_file_access(file_path):
    if is_secret_file(file_path):
        block(
            f"`{file_path}`는 비밀값 파일이라 접근이 차단됐습니다(AGENTS.md Core Rules: "
            "커밋하거나 출력하지 않습니다).\n"
            "설정 예시가 필요하면 `.env.backend.example` 쪽을 수정하세요."
        )


def main():
    try:
        payload = json.load(sys.stdin)
    except Exception:
        sys.exit(0)

    tool = payload.get("tool_name", "")
    tool_input = payload.get("tool_input", {}) or {}
    if tool == "Bash":
        check_bash(tool_input.get("command", ""))
    elif tool == "Grep":
        # Grep은 file_path가 아니라 path/glob으로 대상을 지정하고 내용을 그대로 출력한다.
        for key in ("path", "glob"):
            check_file_access(tool_input.get(key, "") or "")
    elif tool in ("Read", "Edit", "Write", "NotebookEdit"):
        check_file_access(tool_input.get("file_path", ""))

    sys.exit(0)


if __name__ == "__main__":
    main()
