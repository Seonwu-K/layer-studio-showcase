import { seedAdmin, seedStudent } from "./support/accounts.ts";
import { requestReworkViaApi, submitNewQuestViaApi } from "./support/api.ts";
import { sampleImage } from "./support/sample-image.ts";
import { gotoHydrated, openLobbyWindow } from "./support/session.ts";
import { createRunId, expect, test } from "./support/test.ts";

test("보완 요청을 받은 학생이 제출 이력에서 피드백을 확인하고 재제출하면 다시 검수 중이 된다", async ({
  openApiSession,
  openBrowserSession
}) => {
  const runId = createRunId();
  const questTitle = `E2E 보완 요청 ${runId}`;
  const feedback = `E2E 보완 피드백 ${runId}`;
  const adminApi = await openApiSession(seedAdmin);
  const studentApi = await openApiSession(seedStudent);
  const { submissionId } = await submitNewQuestViaApi(adminApi, studentApi, questTitle);
  await requestReworkViaApi(adminApi, submissionId, feedback);

  const page = await openBrowserSession(seedStudent);
  const missionWindow = await openLobbyWindow(page, "미션", "MISSION");
  const missionCard = missionWindow.getByRole("button", { name: questTitle });

  await test.step("제출 이력에서 1차 제출 상태와 검수 피드백을 확인한다", async () => {
    await expect(missionCard).toContainText("보완 요청");
    await missionCard.click();
    await expect(missionWindow.getByRole("heading", { name: questTitle })).toBeVisible();
    await expect(missionWindow.getByRole("button", { name: "1차 제출" })).toContainText("상태: 보완 요청");

    const feedbackEntry = missionWindow.getByRole("button", { name: "1차 검수 피드백" });
    await expect(feedbackEntry).toContainText(feedback);
    await feedbackEntry.click();

    const feedbackWindow = page.getByRole("region", { name: "FEEDBACK" });
    await expect(feedbackWindow.getByRole("heading", { name: "1차 검수 피드백" })).toBeVisible();
    await expect(feedbackWindow).toContainText(feedback);
    await feedbackWindow.getByRole("button", { name: "창 닫기" }).click();
    await expect(feedbackWindow).toHaveCount(0);
  });

  await test.step("재제출하면 미션이 검수 중으로 돌아가고 2차 제출이 이력에 쌓인다", async () => {
    await missionWindow.getByRole("button", { name: "재제출" }).click();

    const submitWindow = page.getByRole("region", { name: "SUBMIT" });
    await expect(submitWindow.getByText("미션 재제출")).toBeVisible();
    await expect(submitWindow.getByRole("heading", { name: questTitle })).toBeVisible();
    await submitWindow.getByLabel("제출 설명").fill(`E2E 재제출 ${runId}`);
    await submitWindow.getByLabel("이미지 파일").setInputFiles(sampleImage);
    await submitWindow.getByRole("button", { name: "선택한 이미지 업로드" }).click();
    await expect(submitWindow.getByRole("img", { name: "업로드된 제출 이미지" })).toBeVisible();
    await submitWindow.getByRole("button", { name: "재제출", exact: true }).click();
    await expect(submitWindow.getByText(/제출 #\d+ 접수가 완료되었습니다\./)).toBeVisible();

    await expect(missionCard).toContainText("검수 중");
    await expect(missionWindow.getByRole("button", { name: "2차 제출" })).toBeVisible();
    await expect(missionWindow.getByRole("button", { name: "재제출" })).toHaveCount(0);
  });

  await test.step("새로고침해도 검수 중 상태와 두 번의 제출 이력이 남아 있다", async () => {
    await gotoHydrated(page, "/");
    const reopenedWindow = await openLobbyWindow(page, "미션", "MISSION");
    const reopenedCard = reopenedWindow.getByRole("button", { name: questTitle });
    await expect(reopenedCard).toContainText("검수 중");
    await reopenedCard.click();
    await expect(reopenedWindow.getByRole("heading", { name: questTitle })).toBeVisible();
    await expect(reopenedWindow.getByRole("button", { name: "1차 검수 피드백" })).toContainText(feedback);
    await expect(reopenedWindow.getByRole("button", { name: "2차 제출" })).toBeVisible();
  });
});
