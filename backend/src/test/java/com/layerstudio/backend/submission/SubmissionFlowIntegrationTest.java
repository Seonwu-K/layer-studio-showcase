package com.layerstudio.backend.submission;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SubmissionFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("학생은 과제를 제출하고 이력과 상세를 조회할 수 있다")
    void createSubmissionAndReadHistory() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");

        MvcResult createResult = mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "구도와 비율을 신경 써서 그렸습니다.",
                                  "imageUrls": [
                                    "/uploads/submission-1.png",
                                    "/uploads/submission-2.png"
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.submissionRound").value(1))
                .andReturn();

        long submissionId = extractId(createResult.getResponse().getContentAsString(), "submissionId");

        mockMvc.perform(get("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].submissionId").value(submissionId))
                .andExpect(jsonPath("$.data.items[0].isActive").value(true));

        mockMvc.perform(get("/api/me/submissions/%d".formatted(submissionId))
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrls[0]").value("/uploads/submission-1.png"));
    }

    @Test
    @DisplayName("이전 제출이 검수 대기 중이면 같은 과제에 다시 제출할 수 없다")
    void forbidResubmittingWhilePreviousSubmissionIsPending() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");

        createSubmission(studentSession, userQuestId);

        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "검수 대기 중인데 또 제출합니다.",
                                  "imageUrls": ["/uploads/submission-2.png"]
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_QUEST_NOT_SUBMITTABLE"));
    }

    @Test
    @DisplayName("승인된 과제를 다시 제출하면 이전 보상이 회수되고 다시 검수 대기 상태가 된다")
    void resubmittingAfterApprovalReversesPreviousReward() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long submissionId = createSubmission(studentSession, userQuestId);
        approveSubmission(adminSession, submissionId);

        User approvedStudent = userRepository.findByEmail("student@layerstudio.local").orElseThrow();
        assertThat(approvedStudent.getExp()).isEqualTo(30);
        assertThat(approvedStudent.getPoint()).isEqualTo(10);

        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "더 다듬어서 다시 제출합니다.",
                                  "imageUrls": ["/uploads/submission-2.png"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionRound").value(2));

        User resubmittedStudent = userRepository.findByEmail("student@layerstudio.local").orElseThrow();
        assertThat(resubmittedStudent.getExp()).isEqualTo(0);
        assertThat(resubmittedStudent.getPoint()).isEqualTo(0);

        mockMvc.perform(get("/api/me/user-quests/%d".formatted(userQuestId))
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNDER_REVIEW"));
    }

    @Test
    @DisplayName("재제출 전 포인트를 일부 써서 잔액이 이전 보상보다 적으면, 전액 회수가 불가능하므로 재제출 자체가 거부된다")
    void resubmittingAfterPartialSpendIsRejectedWhenBalanceCannotCoverFullClawback() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long submissionId = createSubmission(studentSession, userQuestId);
        approveSubmission(adminSession, submissionId);

        User approvedStudent = userRepository.findByEmail("student@layerstudio.local").orElseThrow();
        assertThat(approvedStudent.getExp()).isEqualTo(30);
        assertThat(approvedStudent.getPoint()).isEqualTo(10);

        // 이전 보상(포인트 10)보다 적은 2포인트만 남도록 상점 구매 등으로 미리 소비한 상황을 재현.
        // 이 테스트의 관심사는 회수 거부라서 원장을 거치지 않고 잔액만 직접 줄인다.
        approvedStudent.changePoint(-8);
        userRepository.save(approvedStudent);

        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "포인트를 좀 쓴 뒤 다시 제출합니다.",
                                  "imageUrls": ["/uploads/submission-2.png"]
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_REWARD_CLAWBACK_INSUFFICIENT_BALANCE"));

        // 재제출 자체가 거부됐으므로 잔액도, 과제 상태도 그대로 유지돼야 한다 — 이전 버그(부분
        // 회수)는 여기서 회수를 진행해 "소비 → 재제출 → 재승인" 반복으로 보상이 순증가할 수 있었다.
        User untouchedStudent = userRepository.findByEmail("student@layerstudio.local").orElseThrow();
        assertThat(untouchedStudent.getPoint()).isEqualTo(2);

        mockMvc.perform(get("/api/me/user-quests/%d".formatted(userQuestId))
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    @DisplayName("수정 요청을 받은 과제는 다시 제출할 수 있다")
    void allowResubmittingAfterReworkRequested() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long submissionId = createSubmission(studentSession, userQuestId);

        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "REWORK_REQUESTED",
                                  "feedback": {
                                    "content": "다시 그려주세요.",
                                    "imageUrls": []
                                  },
                                  "reworkDueAt": "2099-06-05T23:59:59"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "다시 제출합니다.",
                                  "imageUrls": ["/uploads/submission-2.png"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionRound").value(2));
    }

    private void approveSubmission(HttpSession adminSession, long submissionId) throws Exception {
        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "APPROVED",
                                  "feedback": {
                                    "content": "좋습니다.",
                                    "imageUrls": []
                                  }
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("관리자는 제출을 승인하고 공개 아카이브로 노출할 수 있다")
    void reviewSubmissionAndExposeArchive() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long submissionId = createSubmission(studentSession, userQuestId);

        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "APPROVED",
                                  "feedback": {
                                    "content": "좋은 비율입니다.",
                                    "imageUrls": []
                                  },
                                  "archive": {
                                    "isPublic": true
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.userQuestStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.archive.isPublic").value(true));

        User reviewedStudent = userRepository.findByEmail("student@layerstudio.local").orElseThrow();
        assertThat(reviewedStudent.getExp()).isEqualTo(30);
        assertThat(reviewedStudent.getPoint()).isEqualTo(10);

        mockMvc.perform(get("/api/admin/submissions/%d".formatted(submissionId))
                        .session((MockHttpSession) adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.feedback.content").value("좋은 비율입니다."));

        mockMvc.perform(get("/api/archives"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].submissionId").value(submissionId))
                .andExpect(jsonPath("$.data.items[0].author.nickname").value("layer_student"));
    }
    private long createQuestTemplate(HttpSession adminSession) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/quest-templates")
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "인체 크로키 10장",
                                  "description": "전신 비율을 의식하며 크로키를 진행하세요.",
                                  "isActive": true,
                                  "difficulty": "NORMAL",
                                  "category": "DAILY",
                                  "tags": ["크로키", "인체", "기본기"],
                                  "imageUrls": ["/uploads/reference-1.png"],
                                  "rewardExp": 30,
                                  "rewardPoint": 10
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        return extractId(result.getResponse().getContentAsString(), "questTemplateId");
    }

    private long assignUserQuest(HttpSession adminSession, long questTemplateId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/user-quests")
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 2,
                                  "questTemplateId": %d,
                                  "dueAt": "2099-06-01T23:59:59"
                                }
                                """.formatted(questTemplateId)))
                .andExpect(status().isOk())
                .andReturn();

        return extractId(result.getResponse().getContentAsString(), "userQuestId");
    }

    private long createSubmission(HttpSession studentSession, long userQuestId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "구도와 비율을 신경 써서 그렸습니다.",
                                  "imageUrls": [
                                    "/uploads/submission-1.png"
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        return extractId(result.getResponse().getContentAsString(), "submissionId");
    }

    @Test
    @DisplayName("파일 API가 발급하지 않은 이미지 URL로는 제출할 수 없다")
    void createSubmissionRejectsUrlNotIssuedByFileApi() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long userQuestId = assignUserQuest(adminSession, createQuestTemplate(adminSession));
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");

        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "외부 이미지",
                                  "imageUrls": ["/uploads/ok.png", "https://evil.example/pixel.png"]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        // 거부된 제출은 과제 상태를 바꾸지 않는다. 같은 과제에 정상 제출이 그대로 가능하다.
        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description": "정상 제출", "imageUrls": ["/uploads/ok.png"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionRound").value(1));
    }

    private long extractId(String content, String fieldName) {
        String idValue = content.replaceAll(".*\"" + fieldName + "\":(\\d+).*", "$1");
        return Long.parseLong(idValue);
    }
}
