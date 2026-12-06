import type { Page } from "@playwright/test";
import { seedAdmin, seedStudent } from "./support/accounts.ts";
import { sampleImage } from "./support/sample-image.ts";
import { gotoHydrated } from "./support/session.ts";
import { createRunId, expect, test } from "./support/test.ts";

const rewardPoint = 37;

async function readMyPagePointBalance(page: Page) {
  await gotoHydrated(page, "/me");
  const balanceText = await page.getByTestId("my-point-balance").innerText();
  return Number(balanceText.replaceAll(",", ""));
}

async function openMissionWindow(page: Page) {
  await page.getByRole("button", { name: "시스템 패널 열기" }).click();
  await page.getByRole("navigation", { name: "로비 섹션 이동" }).getByRole("button", { name: "미션" }).click();
  return page.getByRole("region", { name: "MISSION" });
}

test("관리자가 과제를 만들어 부여하고 학생이 제출하면, 승인 후 학생 포인트가 보상만큼 늘어난다", async ({
  openBrowserSession
}) => {
  const runId = createRunId();
  const questTitle = `E2E 핵심 루프 ${runId}`;
  const adminPage = await openBrowserSession(seedAdmin);
  const studentPage = await openBrowserSession(seedStudent);
  const adminMenu = adminPage.getByRole("navigation", { name: "관리자 메뉴" });

  const balanceBefore = await readMyPagePointBalance(studentPage);

  await test.step("관리자가 과제 템플릿을 만든다", async () => {
    await gotoHydrated(adminPage, "/admin");
    // 사이드바 그룹은 기본으로 펼쳐져 있다.
    await adminMenu.getByRole("link", { name: "과제 템플릿" }).click();
    await adminPage.getByRole("button", { name: "새 템플릿 생성" }).click();

    const templateDialog = adminPage.getByRole("dialog");
    await templateDialog.getByLabel("과제 제목").fill(questTitle);
    await templateDialog.getByLabel("과제 설명").fill("E2E가 만든 과제입니다. 이미지 한 장을 제출합니다.");
    await templateDialog.getByLabel("보상 포인트 (Point)").fill(String(rewardPoint));
    await templateDialog.getByLabel("참고 이미지 파일 선택").setInputFiles(sampleImage);

    // 고르기만 하고 올리지 않으면 저장되지 않는다.
    await templateDialog.getByRole("button", { name: "템플릿 생성", exact: true }).click();
    await expect(adminPage.getByText(/아직 올리지 않은 참고 이미지가 있습니다\./)).toBeVisible();

    await templateDialog.getByRole("button", { name: "선택한 참고 이미지 업로드" }).click();
    await expect(templateDialog.getByRole("button", { name: "업로드된 참고 이미지 1 제거" })).toBeVisible();
    await templateDialog.getByRole("button", { name: "템플릿 생성", exact: true }).click();

    await expect(adminPage.getByText(/과제 템플릿 #\d+ 생성이 완료되었습니다\./)).toBeVisible();
    await expect(adminPage.getByRole("row").filter({ hasText: questTitle })).toBeVisible();
  });

  await test.step("관리자가 시드 학생에게 과제를 부여한다", async () => {
    await adminMenu.getByRole("link", { name: "사용자 과제" }).click();
    await adminPage.getByRole("button", { name: "과제 부여", exact: true }).click();

    const assignDialog = adminPage.getByRole("dialog");
    await assignDialog
      .getByLabel("대상 학생")
      .selectOption({ label: `${seedStudent.nickname} (${seedStudent.email})` });
    await assignDialog.getByLabel("과제 템플릿").selectOption({ label: `${questTitle} / 쉬움 (EASY)` });
    await assignDialog.getByRole("button", { name: "과제 부여", exact: true }).click();

    await expect(adminPage.getByText(/과제 부여가 완료되었습니다\./)).toBeVisible();
    await expect(adminPage.getByRole("row").filter({ hasText: questTitle })).toContainText("할당됨");
  });

  await test.step("학생이 로비 미션 창에서 이미지를 올려 제출한다", async () => {
    await gotoHydrated(studentPage, "/");
    const missionWindow = await openMissionWindow(studentPage);
    await missionWindow.getByRole("button", { name: questTitle }).click();
    await expect(missionWindow.getByRole("heading", { name: questTitle })).toBeVisible();
    await expect(missionWindow.getByText(`${rewardPoint} P`)).toBeVisible();

    // 관리자가 올린 참고 이미지를 학생이 보고 크게 열 수 있다.
    await missionWindow.getByRole("button", { name: "참고 이미지 1 크게 보기" }).click();
    const lightbox = studentPage.getByRole("dialog", { name: "참고 이미지 크게 보기" });
    await expect(lightbox.getByRole("img", { name: "참고 이미지" })).toBeVisible();
    await studentPage.keyboard.press("Escape");
    await expect(lightbox).toHaveCount(0);

    await missionWindow.getByRole("button", { name: "미션 제출" }).click();

    const submitWindow = studentPage.getByRole("region", { name: "SUBMIT" });
    await expect(submitWindow.getByRole("heading", { name: questTitle })).toBeVisible();
    await submitWindow.getByLabel("제출 설명").fill(`E2E 제출 ${runId}`);
    await submitWindow.getByLabel("이미지 파일").setInputFiles(sampleImage);
    await submitWindow.getByRole("button", { name: "선택한 이미지 업로드" }).click();

    const uploadedImage = submitWindow.getByRole("img", { name: "업로드된 제출 이미지" });
    await expect(uploadedImage).toBeVisible();
    await expect
      .poll(() => uploadedImage.evaluate((image: HTMLImageElement) => image.complete && image.naturalWidth > 0))
      .toBe(true);

    await submitWindow.getByRole("button", { name: "제출", exact: true }).click();
    await expect(submitWindow.getByText(/제출 #\d+ 접수가 완료되었습니다\./)).toBeVisible();
    await expect(missionWindow.getByRole("button", { name: questTitle })).toContainText("검수 중");
  });

  await test.step("관리자가 제출물을 확인하고 승인한다", async () => {
    await gotoHydrated(adminPage, "/admin/user-quests");
    const assignedRow = adminPage.getByRole("row").filter({ hasText: questTitle });
    await expect(assignedRow).toContainText("검수 중");
    await assignedRow.getByRole("link", { name: "최근 제출본 검토" }).click();

    await expect(adminPage.getByRole("heading", { name: "제출 검수 상세" })).toBeVisible();
    await expect(adminPage.getByText(`E2E 제출 ${runId}`)).toBeVisible();
    await expect(adminPage.getByRole("img", { name: "submission preview" })).toBeVisible();

    await adminPage.getByRole("button", { name: "과제 피드백 남기기" }).click();
    const reviewDialog = adminPage.getByRole("dialog");
    await reviewDialog.getByLabel("결정").selectOption({ label: "승인" });
    await reviewDialog.getByRole("textbox", { name: /^피드백/ }).fill(`E2E 승인 ${runId}`);
    await reviewDialog.getByRole("button", { name: "피드백 저장" }).click();

    await expect(adminPage.getByText(/검수 결과가 승인됨로 반영되었습니다\./)).toBeVisible();
    await expect(adminPage.getByText(`E2E 승인 ${runId}`)).toBeVisible();
  });

  await test.step("학생의 포인트가 보상만큼 늘고 미션이 완료로 옮겨진다", async () => {
    expect(await readMyPagePointBalance(studentPage)).toBe(balanceBefore + rewardPoint);

    await gotoHydrated(studentPage, "/");
    const missionWindow = await openMissionWindow(studentPage);
    await missionWindow.getByRole("tab", { name: "완료" }).click();
    await expect(missionWindow.getByRole("button", { name: questTitle })).toContainText("승인됨");
  });
});
