import { seedAdmin, seedStudent } from "./support/accounts.ts";
import {
  fetchCurrentUserViaApi,
  fetchShopItemsViaApi,
  grantPointsThroughApprovedQuestViaApi,
  lowerVividHpThroughOverdueQuestViaApi
} from "./support/api.ts";
import { gotoHydrated } from "./support/session.ts";
import { createRunId, expect, test } from "./support/test.ts";

function formatPoint(point: number) {
  return `${point.toLocaleString("ko-KR")} P`;
}

test("학생이 상점에서 회복 아이템을 사면 보유 포인트가 가격만큼 줄고 구매 이력에 남는다", async ({
  openApiSession,
  openBrowserSession
}) => {
  const runId = createRunId();
  const adminApi = await openApiSession(seedAdmin);
  const studentApi = await openApiSession(seedStudent);

  const battery = (await fetchShopItemsViaApi(studentApi))
    .filter((item) => item.effectType === "HP_POTION" && item.isActive)
    .sort((left, right) => left.price - right.price)[0];
  expect(battery, "활성 회복 아이템이 하나 이상 있어야 한다").toBeDefined();

  await grantPointsThroughApprovedQuestViaApi(adminApi, studentApi, battery.price, `E2E 상점 포인트 준비 ${runId}`);
  if ((await fetchCurrentUserViaApi(studentApi)).syncRate >= 100) {
    await lowerVividHpThroughOverdueQuestViaApi(adminApi, studentApi, `E2E 상점 HP 준비 ${runId}`);
  }
  const balanceBefore = (await fetchCurrentUserViaApi(studentApi)).point;

  const page = await openBrowserSession(seedStudent);
  await gotoHydrated(page, "/shop");
  const balance = page.getByTestId("shop-point-balance");
  await expect(balance).toHaveText(formatPoint(balanceBefore));

  const batteryCard = page.getByRole("article").filter({
    has: page.getByRole("heading", { name: battery.name, exact: true })
  });
  await expect(batteryCard).toContainText(formatPoint(battery.price));
  await batteryCard.getByRole("button", { name: "구매하기" }).click();

  await expect(page.getByRole("main").getByRole("status")).toHaveText("구매가 완료되었습니다.");
  await expect(balance).toHaveText(formatPoint(balanceBefore - battery.price));

  await page.getByRole("button", { name: "구매 이력" }).click();
  const latestPurchase = page.getByRole("dialog", { name: "구매 이력" }).getByRole("row").nth(1);
  await expect(latestPurchase).toContainText(battery.name);
  await expect(latestPurchase).toContainText(formatPoint(battery.price));

  await gotoHydrated(page, "/shop");
  await expect(page.getByTestId("shop-point-balance")).toHaveText(formatPoint(balanceBefore - battery.price));
});
