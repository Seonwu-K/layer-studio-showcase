export type FeatureRole = "guest" | "student" | "admin";

export type Feature = {
  id: string;
  name: string;
  role: FeatureRole;
  route: string;
  specs: string[];
};

const authSpec = "e2e/auth.spec.ts";
const accessControlSpec = "e2e/access-control.spec.ts";
const entryGateSpec = "e2e/entry-gate.spec.ts";
const questCoreLoopSpec = "e2e/quest-core-loop.spec.ts";
const shopPurchaseSpec = "e2e/shop-purchase.spec.ts";
const guestBrowseSpec = "e2e/guest-browse.spec.ts";
const studentAccountSpec = "e2e/student-account.spec.ts";
const missionReworkSpec = "e2e/mission-rework.spec.ts";
const operationalReportSpec = "e2e/operational-report.spec.ts";
const galleryPostSpec = "e2e/gallery-post.spec.ts";
const adminShopSpec = "e2e/admin-shop.spec.ts";
const adminUsersSpec = "e2e/admin-users.spec.ts";
const adminDialogueSpec = "e2e/admin-dialogue.spec.ts";
const adminGalleryCategorySpec = "e2e/admin-gallery-category.spec.ts";
const adminSettingsSpec = "e2e/admin-settings.spec.ts";
const minigameSpec = "e2e/minigame.spec.ts";

export const featureMap: Feature[] = [
  { id: "guest.entry-gate.pass", name: "하루 한 번 입장 게이트 통과", role: "guest", route: "/", specs: [entryGateSpec] },
  { id: "guest.lobby.view", name: "비로그인 로비 둘러보기", role: "guest", route: "/", specs: [guestBrowseSpec] },
  { id: "guest.gallery.browse", name: "갤러리 목록·상세 열람", role: "guest", route: "/gallery", specs: [guestBrowseSpec] },
  { id: "guest.archive.browse", name: "공개 아카이브 목록·상세 열람", role: "guest", route: "/archive", specs: [guestBrowseSpec] },
  { id: "guest.shop.browse", name: "상점 아이템 둘러보기", role: "guest", route: "/shop", specs: [guestBrowseSpec] },
  { id: "guest.signup.discord", name: "디스코드 인증 회원가입", role: "guest", route: "/signup", specs: [] },
  { id: "guest.login.password", name: "이메일·비밀번호 로그인", role: "guest", route: "/login", specs: [authSpec] },
  { id: "guest.login.discord", name: "디스코드 로그인", role: "guest", route: "/login", specs: [] },
  {
    id: "guest.protected.blocked",
    name: "로그인·권한이 없는 보호 화면 접근 차단",
    role: "guest",
    route: "/me",
    specs: [accessControlSpec]
  },

  { id: "student.lobby.enter", name: "로그인 후 메인 로비 진입", role: "student", route: "/", specs: [authSpec] },
  { id: "student.logout", name: "로그아웃", role: "student", route: "/", specs: [studentAccountSpec] },
  { id: "student.mission.view", name: "미션 목록·상세 확인", role: "student", route: "/", specs: [questCoreLoopSpec] },
  { id: "student.mission.submit", name: "미션 결과물 이미지 제출", role: "student", route: "/", specs: [questCoreLoopSpec] },
  { id: "student.mission.resubmit", name: "보완 요청 후 재제출", role: "student", route: "/", specs: [missionReworkSpec] },
  { id: "student.mission.history", name: "제출 이력·검수 피드백 확인", role: "student", route: "/", specs: [missionReworkSpec] },
  { id: "student.reward.point", name: "승인 보상 포인트 적립 확인", role: "student", route: "/me", specs: [questCoreLoopSpec] },
  { id: "student.ranking.view", name: "랭킹 확인", role: "student", route: "/", specs: [studentAccountSpec] },
  { id: "student.minigame.play", name: "미니게임 플레이와 기록 저장", role: "student", route: "/", specs: [minigameSpec] },
  { id: "student.report.send", name: "운영 리포트 보내기", role: "student", route: "/", specs: [operationalReportSpec] },
  { id: "student.mypage.view", name: "마이페이지 활동 요약 확인", role: "student", route: "/me", specs: [studentAccountSpec] },
  { id: "student.profile.image", name: "프로필 사진 변경", role: "student", route: "/me", specs: [studentAccountSpec] },
  { id: "student.gallery.post", name: "갤러리 작품 등록", role: "student", route: "/gallery/new", specs: [galleryPostSpec] },
  { id: "student.artwork.react", name: "작품 댓글·좋아요", role: "student", route: "/gallery/[galleryPostId]", specs: [galleryPostSpec] },
  { id: "student.shop.purchase", name: "상점 아이템 구매", role: "student", route: "/shop", specs: [shopPurchaseSpec] },
  { id: "student.shop.history", name: "상점 구매 이력 확인", role: "student", route: "/shop", specs: [shopPurchaseSpec] },

  { id: "admin.console.enter", name: "관리자 콘솔 대시보드 진입", role: "admin", route: "/admin", specs: [authSpec] },
  {
    id: "admin.quest-template.manage",
    name: "과제 템플릿·카테고리 관리",
    role: "admin",
    route: "/admin/quest-templates",
    specs: [questCoreLoopSpec]
  },
  { id: "admin.user-quest.assign", name: "학생에게 과제 부여", role: "admin", route: "/admin/user-quests", specs: [questCoreLoopSpec] },
  {
    id: "admin.submission.review",
    name: "제출 내역 조회와 검수(승인·보완 요청·거부)·피드백",
    role: "admin",
    route: "/admin/submissions/[submissionId]",
    specs: [questCoreLoopSpec]
  },
  { id: "admin.archive.manage", name: "아카이브 공개·대표 이미지 운영", role: "admin", route: "/admin/archives", specs: [] },
  {
    id: "admin.gallery-category.manage",
    name: "갤러리 카테고리 추가·이름 변경·순서 변경·삭제",
    role: "admin",
    route: "/admin/gallery-categories",
    specs: [adminGalleryCategorySpec]
  },
  { id: "admin.user.status", name: "사용자 계정 상태 관리", role: "admin", route: "/admin/users", specs: [adminUsersSpec] },
  { id: "admin.user-activity.view", name: "사용자 활동 내역 조회", role: "admin", route: "/admin/user-activity", specs: [adminUsersSpec] },
  { id: "admin.shop-item.manage", name: "상점 아이템 가격·노출 관리", role: "admin", route: "/admin/shop-items", specs: [adminShopSpec] },
  { id: "admin.shop-purchase.view", name: "학생 구매 이력 조회", role: "admin", route: "/admin/shop-purchases", specs: [adminShopSpec] },
  { id: "admin.dialogue.manage", name: "캐릭터 대사 관리", role: "admin", route: "/admin/dialogues", specs: [adminDialogueSpec] },
  {
    id: "admin.settings.manage",
    name: "레벨 기준·리포트 분류 설정",
    role: "admin",
    route: "/admin/settings",
    specs: [adminSettingsSpec]
  },
  { id: "admin.report.manage", name: "운영 리포트 처리", role: "admin", route: "/admin/reports", specs: [operationalReportSpec] }
];

export type FeatureCoverage = {
  total: number;
  covered: Feature[];
  uncovered: Feature[];
};

export function summarizeCoverage(features: Feature[] = featureMap): FeatureCoverage {
  return {
    total: features.length,
    covered: features.filter((feature) => feature.specs.length > 0),
    uncovered: features.filter((feature) => feature.specs.length === 0)
  };
}
