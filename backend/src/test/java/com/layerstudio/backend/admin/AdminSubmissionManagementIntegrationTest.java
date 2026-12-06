package com.layerstudio.backend.admin;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class AdminSubmissionManagementIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("관리자는 제출 목록을 조회할 수 있다")
    void listSubmissionsByAdmin() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        createSubmission(studentSession, userQuestId);

        mockMvc.perform(get("/api/admin/submissions")
                        .session((MockHttpSession) adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].studentNickname").value("layer_student"))
                .andExpect(jsonPath("$.data.items[0].questTitle").value("인체 크로키 10장"))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING"));
    }

    @Test
    @DisplayName("관리자는 제출 재요청 시 사용자 과제 마감일을 연장할 수 있다")
    void extendDueAtWhenRequestingRework() throws Exception {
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
                                    "content": "손 비율을 다시 확인해주세요.",
                                    "imageUrls": []
                                  },
                                  "archive": null,
                                  "reworkDueAt": "2099-06-05T23:59:59"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionStatus").value("REWORK_REQUESTED"))
                .andExpect(jsonPath("$.data.userQuestStatus").value("REWORK_REQUESTED"))
                .andExpect(jsonPath("$.data.userQuestDueAt").value("2099-06-05T23:59:59"));

        mockMvc.perform(get("/api/admin/user-quests?userId=2")
                        .session((MockHttpSession) adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].userQuestId").value(userQuestId))
                .andExpect(jsonPath("$.data.items[0].dueAt").value("2099-06-05T23:59:59"));
    }

    @Test
    @DisplayName("관리자는 제출 재요청 시 과거 마감일로 연장할 수 없다")
    void rejectPastDueAtWhenRequestingRework() throws Exception {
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
                                    "content": "손 비율을 다시 확인해주세요.",
                                    "imageUrls": []
                                  },
                                  "archive": null,
                                  "reworkDueAt": "2000-01-01T00:00:00"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DUE_AT_MUST_BE_FUTURE"));
    }

    @Test
    @DisplayName("파일 API가 발급하지 않은 이미지 URL이 든 피드백은 거부되고 제출은 검수 대기로 남는다")
    void rejectFeedbackImageUrlNotIssuedByFileApi() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long userQuestId = assignUserQuest(adminSession, createQuestTemplate(adminSession));
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long submissionId = createSubmission(studentSession, userQuestId);
        String review = """
                {
                  "decision": "REJECTED",
                  "feedback": { "content": "다시 확인해주세요.", "imageUrls": ["%s"] },
                  "archive": null
                }
                """;

        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(review.formatted("https://evil.example/pixel.png")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        // 거부된 검수는 상태를 바꾸지 않았다. 같은 제출을 정상 피드백으로 다시 검수할 수 있다.
        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(review.formatted("/uploads/feedback.png")))
                .andExpect(status().isOk());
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

    private long extractId(String content, String fieldName) {
        String idValue = content.replaceAll(".*\"" + fieldName + "\":(\\d+).*", "$1");
        return Long.parseLong(idValue);
    }

    @Test
    @DisplayName("검수 결정값으로 PENDING을 보내면 요청 단계에서 거부된다")
    void rejectPendingAsReviewDecision() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        long submissionId = createSubmission(studentSession, userQuestId);

        // PENDING은 검수 대기 상태지 검수 결과가 아니다. 받아주면 제출물은 PENDING인데
        // 과제만 REJECTED가 되어 둘이 어긋나고, 같은 제출물을 반복 검수할 수 있다.
        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "PENDING"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("이미 검수한 제출을 다시 검수하면 거부되고 보상은 한 번만 반영된다")
    void rejectReviewingAnAlreadyReviewedSubmission() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        long questTemplateId = createQuestTemplate(adminSession);
        long userQuestId = assignUserQuest(adminSession, questTemplateId);
        long submissionId = createSubmission(studentSession, userQuestId);

        String firstReview = mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "APPROVED"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String pointAfterFirstReview = mockMvc.perform(get("/api/me/points/summary")
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "REJECTED"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_REVIEW_NOT_ALLOWED"));

        // 거부된 두 번째 검수는 제출 상태도, 이미 지급된 포인트도 바꾸지 않는다.
        assertThat(firstReview).contains("\"submissionStatus\":\"APPROVED\"");
        mockMvc.perform(get("/api/admin/submissions/%d".formatted(submissionId))
                        .session((MockHttpSession) adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        mockMvc.perform(get("/api/me/points/summary")
                        .session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(content().json(pointAfterFirstReview));
    }
}
