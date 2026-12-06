import type { LobbyRepairTarget } from "./types";

export type PendingPurchase = {
  itemId: number;
  target?: LobbyRepairTarget;
  key: string;
};

const targets = ["DARKNESS", "PAINTING", "STATUE", "RIBBON", "LAMP", "KIOSK"];

export function canDiscardPendingPurchase(status: number): boolean {
  // 인증 실패는 현재 요청의 거절일 뿐, 응답을 잃은 최초 구매의 실패를 입증하지 않는다.
  return status >= 400 && status < 500 && ![401, 403, 408, 429].includes(status);
}

export function loadPendingPurchase(storage: Pick<Storage, "getItem">, userId: number): PendingPurchase | null {
  const raw = storage.getItem(`shop-purchase:${userId}`);
  if (!raw) return null;
  try {
    const value = JSON.parse(raw);
    if (!Number.isSafeInteger(value.itemId) || value.itemId <= 0 ||
        typeof value.key !== "string" || !/^[A-Za-z0-9._:-]{1,128}$/.test(value.key) ||
        (value.target !== undefined && !targets.includes(value.target))) return null;
    return value;
  } catch {
    return null;
  }
}

export function savePendingPurchase(storage: Pick<Storage, "setItem">, userId: number, purchase: PendingPurchase) {
  storage.setItem(`shop-purchase:${userId}`, JSON.stringify(purchase));
}

export function clearPendingPurchase(storage: Pick<Storage, "removeItem">, userId: number) {
  storage.removeItem(`shop-purchase:${userId}`);
}
