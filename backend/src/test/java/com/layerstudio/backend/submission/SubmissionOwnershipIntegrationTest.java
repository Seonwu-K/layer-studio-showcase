package com.layerstudio.backend.submission;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.submission.repository.SubmissionRepository;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.user.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code /api/me/**}는 경로에 사용자 ID를 받지 않지만 과제·제출 ID는 받는다. 로그인한 다른 학생이
 * 그 ID만 바꿔 남의 과제를 보거나 대신 제출할 수 없는지 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SubmissionOwnershipIntegrationTest {

    private static final String SUBMISSION_BODY = """
            {"description": "제출", "imageUrls": ["/uploads/submission-1.png"]}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private SubmissionRepository submissionRepository;

    private MockHttpSession ownerSession;
    private MockHttpSession otherStudentSession;
    private long userQuestId;

    @BeforeEach
    void assignQuestToOwner() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        ownerSession = (MockHttpSession) login(mockMvc, "student@layerstudio.local", "password123");
        long ownerId = userRepository.findByEmail("student@layerstudio.local").orElseThrow().getId();

        User other = userRepository.save(new User(
                "other-student@example.com", "unused-test-password", "Other", "other_student", null,
                UserRole.STUDENT, UserStatus.APPROVED, 100, 0, 0));
        otherStudentSession = new MockHttpSession();
        otherStudentSession.setAttribute("AUTHENTICATED_USER_ID", other.getId());

        long templateId = idOf(mockMvc.perform(post("/api/admin/quest-templates")
                        .with(csrf()).session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "인체 크로키 10장",
                                  "description": "설명",
                                  "isActive": true,
                                  "difficulty": "NORMAL",
                                  "category": "DAILY",
                                  "tags": [],
                                  "imageUrls": ["/uploads/reference-1.png"],
                                  "rewardExp": 30,
                                  "rewardPoint": 10
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "questTemplateId");
        userQuestId = idOf(mockMvc.perform(post("/api/admin/user-quests")
                        .with(csrf()).session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": %d, "questTemplateId": %d, "dueAt": "2099-06-01T23:59:59"}
                                """.formatted(ownerId, templateId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "userQuestId");
    }

    @Test
    @DisplayName("다른 학생은 남의 과제에 대신 제출할 수 없고 과제 상태도 바뀌지 않는다")
    void otherStudentCannotSubmitToSomeoneElsesQuest() throws Exception {
        mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf()).session(otherStudentSession)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(submissionRepository.countByUserQuestId(userQuestId)).isZero();
        mockMvc.perform(get("/api/me/user-quests/%d".formatted(userQuestId)).session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"));
    }

    @Test
    @DisplayName("다른 학생은 남의 과제 상세를 볼 수 없다")
    void otherStudentCannotReadSomeoneElsesQuest() throws Exception {
        mockMvc.perform(get("/api/me/user-quests/%d".formatted(userQuestId)).session(otherStudentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("다른 학생은 남의 제출 상세를 볼 수 없고, 본인은 볼 수 있다")
    void otherStudentCannotReadSomeoneElsesSubmission() throws Exception {
        long submissionId = idOf(mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf()).session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON).content(SUBMISSION_BODY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "submissionId");

        mockMvc.perform(get("/api/me/submissions/%d".formatted(submissionId)).session(otherStudentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/me/submissions/%d".formatted(submissionId)).session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submissionId").value(submissionId));
    }

    private long idOf(String body, String field) throws Exception {
        return objectMapper.readTree(body).get("data").get(field).asLong();
    }
}
