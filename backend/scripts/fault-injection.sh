#!/usr/bin/env bash
# 결함 주입 검증: 운영 코드에 알려진 결함을 하나씩 넣고, 그 결함을 잡아야 하는 테스트가 실제로 실패하는지 확인한다.
#
# 변이 테스트(./gradlew pitest)는 도메인 객체의 조건·계산 결함만 만든다. 행 잠금, 원장 기록, 서비스의
# 검증 누락처럼 DB와 트랜잭션에 걸친 결함은 여기서 직접 넣는다. 결함 목록과 해석은
# docs/engineering/test-effectiveness.md를 따른다.
#
# 사용법: backend/ 에서 ./scripts/fault-injection.sh   (Docker 필요, 작업 트리가 깨끗해야 한다)
# 결함이 하나라도 탐지되지 않으면 0이 아닌 값으로 끝난다.
set -uo pipefail

cd "$(dirname "$0")/.."
MAIN=src/main/java/com/layerstudio/backend

if ! git diff --quiet -- "$MAIN"; then
  echo "운영 코드에 커밋하지 않은 변경이 있어 실행하지 않는다." >&2
  exit 2
fi

restore() { git checkout -q -- "$MAIN"; }
trap restore EXIT

undetected=0

# inject <이름> <불변식> <파일> <perl 치환식> <테스트 필터...>
inject() {
  local name=$1 invariant=$2 file=$3 expr=$4
  shift 4
  local filters=()
  for test in "$@"; do filters+=(--tests "$test"); done

  perl -0pi -e "$expr" "$MAIN/$file"
  if git diff --quiet -- "$MAIN/$file"; then
    echo "NOT_APPLIED  $name  ($invariant) 치환 대상이 코드에 없다. 스크립트를 코드에 맞게 고친다."
    undetected=$((undetected + 1))
    return
  fi

  local output summary
  output=$(REQUIRE_DOCKER_TESTS=true ./gradlew test --console=plain -q "${filters[@]}" 2>&1)
  summary=$(printf '%s\n' "$output" | grep '테스트 결과:' | tail -1)
  restore

  if printf '%s' "$summary" | grep -Eq '실패 [1-9]'; then
    echo "DETECTED     $name  ($invariant)  $summary"
  else
    echo "UNDETECTED   $name  ($invariant)  ${summary:-테스트가 실행되지 않음(컴파일 실패 등)}"
    undetected=$((undetected + 1))
  fi
}

inject "구매 시 사용자 행 잠금 제거" "POINT-001, SHOP-001" \
  shop/service/ShopService.java \
  's/userRepository\.findByIdForUpdate\(/userRepository.findById(/g' \
  '*ShopIdempotencyPostgresTest'

inject "검수 시 사용자·제출 행 잠금 제거" "REWARD-003" \
  submission/service/AdminSubmissionReviewService.java \
  's/userRepository\.findByIdForUpdate\(/userRepository.findById(/g; s/findWithDetailsByIdForUpdate\(/findWithDetailsById(/g' \
  '*ConcurrentSubmissionReviewPostgresTest'

inject "제출 시 사용자·과제 행 잠금 제거" "QUEST-001" \
  submission/service/SubmissionService.java \
  's/userRepository\.findByIdForUpdate\(/userRepository.findById(/g; s/userQuestRepository\.findByIdForUpdate\(/userQuestRepository.findById(/g' \
  '*ConcurrentSubmissionReviewPostgresTest'

inject "잔액만 바꾸고 원장 기록 생략" "POINT-002" \
  point/service/PointLedgerService.java \
  's/\n\s*pointLedgerRepository\.save\(new PointLedgerEntry\([^;]*;//' \
  '*PointLedgerFlowIntegrationTest'

inject "재제출 시 보상 전액 회수 가능 여부 확인 제거" "QUEST-002" \
  submission/service/SubmissionService.java \
  's/&& !user\.canPayBack\(/&& false && !user.canPayBack(/' \
  '*SubmissionFlowIntegrationTest'

inject "멱등 키 재사용 시 요청 내용 비교 제거" "SHOP-002" \
  shop/domain/ShopPurchaseRecord.java \
  's/return Objects\.equals\(requestItemId, itemId\) && requestTarget == target;/return true;/' \
  '*ShopIdempotencyPostgresTest'

inject "과제 소유자 확인 제거" "AUTH-001" \
  userquest/domain/UserQuest.java \
  's/if \(!user\.getId\(\)\.equals\(userId\)\) \{/if (false) {/' \
  '*SubmissionOwnershipIntegrationTest'

inject "이미 검수한 제출의 재검수 차단 제거" "REWARD-003" \
  submission/domain/Submission.java \
  's/if \(status != SubmissionStatus\.PENDING\) \{/if (false) {/' \
  '*AdminSubmissionManagementIntegrationTest'

echo
if [ "$undetected" -gt 0 ]; then
  echo "탐지하지 못한 결함: $undetected"
  exit 1
fi
echo "주입한 결함을 모두 탐지했다."
