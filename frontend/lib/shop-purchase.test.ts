import assert from "node:assert/strict";
import { test } from "node:test";
import { canDiscardPendingPurchase, clearPendingPurchase, loadPendingPurchase, savePendingPurchase } from "./shop-purchase.ts";

test("미확정 구매는 사용자별로 보관되고 화면을 다시 열어도 같은 키를 복원한다", () => {
  const values = new Map<string, string>();
  const storage = { getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => { values.set(key, value); },
    removeItem: (key: string) => { values.delete(key); } };
  const attempt = { itemId: 2, target: "LAMP" as const, key: "stable-purchase-key" };
  savePendingPurchase(storage, 1, attempt);
  assert.deepEqual(loadPendingPurchase(storage, 1), attempt);
  assert.equal(loadPendingPurchase(storage, 2), null);
  // 네트워크/서버 오류 뒤에는 삭제하지 않고 같은 요청을 복원한다.
  assert.equal(loadPendingPurchase(storage, 1)?.key, attempt.key);
  clearPendingPurchase(storage, 1);
  assert.equal(loadPendingPurchase(storage, 1), null);
});

test("손상되거나 계약에 없는 구매 정보를 실행하지 않는다", () => {
  for (const value of ["broken", "null", '{"itemId":-1,"key":"test"}',
    '{"itemId":1,"key":"test","target":"UNKNOWN"}']) {
    assert.equal(loadPendingPurchase({ getItem: () => value }, 1), null);
  }
});

test("최초 응답 유실 뒤 인증 오류는 미확정 구매를 지울 근거가 아니다", () => {
  for (const status of [401, 403, 408, 429, 500]) {
    assert.equal(canDiscardPendingPurchase(status), false);
  }
  for (const status of [400, 404, 409]) {
    assert.equal(canDiscardPendingPurchase(status), true);
  }
});
