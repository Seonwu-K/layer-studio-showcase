import assert from "node:assert/strict";
import { test } from "node:test";

import { buildTeacherDashboard, formatPercent } from "./teacher-dashboard.ts";
import type { AdminSubmissionListItem, AdminUserListItem, AdminUserQuestListItem } from "./types.ts";

// 2026-12-09(수) 12:00. 이번 주는 12-07(월)부터 12-13(일)까지다.
const NOW = new Date(2026, 11, 9, 12, 0, 0);

function local(month: number, day: number, hour = 12) {
  const date = new Date(2026, month - 1, day, hour, 0, 0);
  const pad = (value: number) => String(value).padStart(2, "0");
  return `2026-${pad(month)}-${pad(day)}T${pad(date.getHours())}:00:00`;
}

function user(userId: number, nickname: string, overrides: Partial<AdminUserListItem> = {}): AdminUserListItem {
  return {
    userId,
    email: `${nickname}@example.com`,
    name: nickname,
    nickname,
    role: "STUDENT",
    status: "APPROVED",
    discordUserId: null,
    discordUsername: null,
    syncRate: 100,
    createdAt: local(11, 1),
    ...overrides
  };
}

let nextQuestId = 1;
function quest(userId: number, overrides: Partial<AdminUserQuestListItem>): AdminUserQuestListItem {
  nextQuestId += 1;
  return {
    userQuestId: nextQuestId,
    userId,
    nickname: `user${userId}`,
    questTemplateId: 1,
    title: "과제",
    status: "ASSIGNED",
    dueAt: local(12, 20),
    lastSubmittedAt: null,
    latestSubmissionId: null,
    ...overrides
  };
}

function submission(overrides: Partial<AdminSubmissionListItem>): AdminSubmissionListItem {
  return {
    submissionId: 1,
    userQuestId: 1,
    studentId: 1,
    studentNickname: "user1",
    questTitle: "과제",
    submissionRound: 1,
    status: "PENDING",
    submittedAt: local(12, 8),
    reviewedAt: null,
    isLate: false,
    ...overrides
  };
}

test("마감이 지난 미제출 과제, 낮은 HP, 오랜 무제출을 챙길 이유로 든다", () => {
  const dashboard = buildTeacherDashboard(
    [user(1, "late"), user(2, "lowhp", { syncRate: 30 }), user(3, "quiet"), user(4, "fine")],
    [
      quest(1, { dueAt: local(12, 8), lastSubmittedAt: local(12, 7) }),
      quest(1, { status: "REWORK_REQUESTED", dueAt: local(12, 9, 11), lastSubmittedAt: local(12, 7) }),
      quest(3, { lastSubmittedAt: local(12, 1) }),
      quest(4, { lastSubmittedAt: local(12, 8) })
    ],
    [],
    NOW
  );

  const concerns = Object.fromEntries(dashboard.students.map((student) => [student.nickname, student.concerns]));
  assert.deepEqual(concerns.late, ["마감 초과 2건"]);
  assert.deepEqual(concerns.lowhp, ["HP 30"]);
  assert.deepEqual(concerns.quiet, ["7일 넘게 제출 없음"]);
  assert.deepEqual(concerns.fine, []);
  assert.deepEqual(dashboard.studentsNeedingCare.map((student) => student.nickname).sort(), ["late", "lowhp", "quiet"]);
  assert.equal(dashboard.overdueQuests, 2);
});

test("낼 과제가 없는 학생은 제출이 없어도 챙길 학생이 아니다", () => {
  const dashboard = buildTeacherDashboard(
    [user(1, "done"), user(2, "empty"), user(3, "never")],
    [quest(1, { status: "APPROVED", lastSubmittedAt: local(11, 1) }), quest(3, {})],
    [],
    NOW
  );

  const byName = Object.fromEntries(dashboard.students.map((student) => [student.nickname, student]));
  assert.deepEqual(byName.done.concerns, []);
  assert.deepEqual(byName.empty.concerns, []);
  assert.deepEqual(byName.never.concerns, ["제출 기록 없음"]);
  assert.equal(byName.done.approved, 1);
});

test("검수 중이거나 승인된 과제는 마감이 지나도 마감 초과로 세지 않는다", () => {
  const dashboard = buildTeacherDashboard(
    [user(1, "student")],
    [
      quest(1, { status: "UNDER_REVIEW", dueAt: local(12, 1), lastSubmittedAt: local(12, 8) }),
      quest(1, { status: "APPROVED", dueAt: local(12, 1), lastSubmittedAt: local(12, 8) })
    ],
    [],
    NOW
  );

  assert.equal(dashboard.students[0].overdue, 0);
  assert.equal(dashboard.students[0].underReview, 1);
});

test("관리자, 승인 대기, 정지된 계정은 학생 목록에 넣지 않는다", () => {
  const dashboard = buildTeacherDashboard(
    [
      user(1, "admin", { role: "ADMIN" }),
      user(2, "pending", { status: "PENDING" }),
      user(3, "suspended", { status: "SUSPENDED" }),
      user(4, "student")
    ],
    [],
    [],
    NOW
  );

  assert.deepEqual(dashboard.students.map((student) => student.nickname), ["student"]);
});

test("챙길 이유가 많은 학생이 위로 온다", () => {
  const dashboard = buildTeacherDashboard(
    [user(1, "fine"), user(2, "one", { syncRate: 10 }), user(3, "two", { syncRate: 20 })],
    [quest(3, { dueAt: local(12, 1), lastSubmittedAt: local(12, 8) })],
    [],
    NOW
  );

  assert.deepEqual(dashboard.students.map((student) => student.nickname), ["two", "one", "fine"]);
});

test("검수 대기와 그중 재제출을 센다", () => {
  const dashboard = buildTeacherDashboard(
    [],
    [],
    [
      submission({ submissionId: 1 }),
      submission({ submissionId: 2, submissionRound: 2 }),
      submission({ submissionId: 3, status: "APPROVED", submissionRound: 3 })
    ],
    NOW
  );

  assert.equal(dashboard.pendingReviews, 2);
  assert.equal(dashboard.resubmittedReviews, 1);
});

test("이번 주 마감은 월요일부터 일요일까지이고, 낸 과제만 제출로 센다", () => {
  const dashboard = buildTeacherDashboard(
    [user(1, "student")],
    [
      quest(1, { dueAt: local(12, 6, 23) }), // 지난 일요일
      quest(1, { dueAt: local(12, 7, 0), status: "APPROVED" }), // 이번 월요일 0시
      quest(1, { dueAt: local(12, 13, 23), status: "UNDER_REVIEW" }), // 이번 일요일
      quest(1, { dueAt: local(12, 11) }), // 아직 안 냄
      quest(1, { dueAt: local(12, 14, 0) }) // 다음 월요일
    ],
    [],
    NOW
  );

  assert.equal(dashboard.dueThisWeek, 3);
  assert.equal(dashboard.submittedThisWeek, 2);
});

test("지각 비율은 최근 30일 제출만 본다", () => {
  const dashboard = buildTeacherDashboard(
    [],
    [],
    [
      submission({ submittedAt: local(12, 8), isLate: true }),
      submission({ submittedAt: local(12, 1) }),
      submission({ submittedAt: local(10, 1), isLate: true })
    ],
    NOW
  );

  assert.equal(dashboard.recentSubmissions, 2);
  assert.equal(dashboard.recentLateSubmissions, 1);
  assert.equal(formatPercent(1, 2), "50%");
  assert.equal(formatPercent(0, 0), "-");
});
