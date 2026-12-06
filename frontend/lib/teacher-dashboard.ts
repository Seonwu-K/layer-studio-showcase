import type { AdminSubmissionListItem, AdminUserListItem, AdminUserQuestListItem } from "./types";

// 선생님이 "오늘 누구를 챙겨야 하나"를 보는 대시보드의 계산(#165).
// 화면과 분리해 두어 기준을 테스트로 고정한다.

/** 이 값 이하의 HP는 챙길 학생으로 본다. 로비에서 NPC 상태가 바뀌는 기준과 같다. */
export const LOW_HP_THRESHOLD = 30;
/** 진행 중인 과제가 있는데 이 기간 동안 제출이 없으면 챙길 학생으로 본다. */
export const INACTIVE_DAYS = 7;

const DAY_MS = 24 * 60 * 60 * 1000;

export type StudentSummary = {
  userId: number;
  nickname: string;
  hp: number;
  /** 아직 제출해야 하는 과제(부여됨, 보완 요청). */
  inProgress: number;
  /** inProgress 중 마감이 지난 것. */
  overdue: number;
  underReview: number;
  approved: number;
  lastSubmittedAt: string | null;
  /** 챙겨야 하는 이유. 비어 있으면 챙길 학생이 아니다. */
  concerns: string[];
};

export type TeacherDashboard = {
  pendingReviews: number;
  /** pendingReviews 중 보완 요청 뒤에 다시 낸 것. */
  resubmittedReviews: number;
  overdueQuests: number;
  dueThisWeek: number;
  submittedThisWeek: number;
  recentSubmissions: number;
  recentLateSubmissions: number;
  students: StudentSummary[];
  studentsNeedingCare: StudentSummary[];
};

function needsSubmission(quest: AdminUserQuestListItem) {
  return quest.status === "ASSIGNED" || quest.status === "REWORK_REQUESTED";
}

/** 월요일 0시부터 다음 월요일 0시 전까지. */
function weekRange(now: Date) {
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  start.setDate(start.getDate() - ((start.getDay() + 6) % 7));
  const end = new Date(start);
  end.setDate(end.getDate() + 7);
  return { start: start.getTime(), end: end.getTime() };
}

function summarizeStudent(
  student: AdminUserListItem,
  quests: AdminUserQuestListItem[],
  nowMs: number
): StudentSummary {
  const pendingQuests = quests.filter(needsSubmission);
  const overdue = pendingQuests.filter((quest) => new Date(quest.dueAt).getTime() < nowMs).length;

  let lastSubmittedAt: string | null = null;
  for (const quest of quests) {
    if (quest.lastSubmittedAt && (lastSubmittedAt === null || quest.lastSubmittedAt > lastSubmittedAt)) {
      lastSubmittedAt = quest.lastSubmittedAt;
    }
  }

  const concerns: string[] = [];
  if (overdue > 0) {
    concerns.push(`마감 초과 ${overdue}건`);
  }
  if (student.syncRate <= LOW_HP_THRESHOLD) {
    concerns.push(`HP ${student.syncRate}`);
  }
  // 낼 과제가 없는 학생은 제출이 없어도 문제가 아니다.
  if (pendingQuests.length > 0) {
    if (lastSubmittedAt === null) {
      concerns.push("제출 기록 없음");
    } else if (nowMs - new Date(lastSubmittedAt).getTime() > INACTIVE_DAYS * DAY_MS) {
      concerns.push(`${INACTIVE_DAYS}일 넘게 제출 없음`);
    }
  }

  return {
    userId: student.userId,
    nickname: student.nickname,
    hp: student.syncRate,
    inProgress: pendingQuests.length,
    overdue,
    underReview: quests.filter((quest) => quest.status === "UNDER_REVIEW").length,
    approved: quests.filter((quest) => quest.status === "APPROVED").length,
    lastSubmittedAt,
    concerns
  };
}

export function buildTeacherDashboard(
  users: AdminUserListItem[],
  userQuests: AdminUserQuestListItem[],
  submissions: AdminSubmissionListItem[],
  now: Date
): TeacherDashboard {
  const nowMs = now.getTime();
  const week = weekRange(now);

  // 승인된 학생만 본다. 승인 대기나 정지된 계정은 과제를 진행하지 않는다.
  const students = users
    .filter((user) => user.role === "STUDENT" && user.status === "APPROVED")
    .map((student) =>
      summarizeStudent(
        student,
        userQuests.filter((quest) => quest.userId === student.userId),
        nowMs
      )
    )
    // 챙길 이유가 많은 학생이 위로 온다.
    .sort(
      (left, right) =>
        right.concerns.length - left.concerns.length ||
        right.overdue - left.overdue ||
        left.hp - right.hp ||
        left.nickname.localeCompare(right.nickname, "ko")
    );

  const pending = submissions.filter((submission) => submission.status === "PENDING");
  const dueThisWeek = userQuests.filter((quest) => {
    const dueMs = new Date(quest.dueAt).getTime();
    return dueMs >= week.start && dueMs < week.end;
  });
  const recent = submissions.filter(
    (submission) => nowMs - new Date(submission.submittedAt).getTime() <= 30 * DAY_MS
  );

  return {
    pendingReviews: pending.length,
    resubmittedReviews: pending.filter((submission) => submission.submissionRound > 1).length,
    overdueQuests: students.reduce((sum, student) => sum + student.overdue, 0),
    dueThisWeek: dueThisWeek.length,
    submittedThisWeek: dueThisWeek.filter((quest) => !needsSubmission(quest)).length,
    recentSubmissions: recent.length,
    recentLateSubmissions: recent.filter((submission) => submission.isLate).length,
    students,
    studentsNeedingCare: students.filter((student) => student.concerns.length > 0)
  };
}

export function formatPercent(part: number, total: number) {
  if (total === 0) {
    return "-";
  }
  return `${Math.round((part / total) * 100)}%`;
}
