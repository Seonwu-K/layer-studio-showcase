package com.layerstudio.backend.operationalreport;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class MyOperationalReportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("내 리포트 목록은 본인이 보낸 리포트만 최신순으로 내려주고 관리자가 바꾼 상태를 반영한다")
    void returnsOnlyMyReportsWithCurrentStatus() throws Exception {
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");

        long firstReportId = createReport(studentSession, "첫 번째 리포트입니다.");
        long secondReportId = createReport(studentSession, "두 번째 리포트입니다.");
        long adminReportId = createReport(adminSession, "관리자가 보낸 리포트입니다.");

        mockMvc.perform(patch("/api/admin/operational-reports/{id}/status", firstReportId)
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "REVIEWING"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/me/operational-reports").session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                // 다른 테스트가 남긴 리포트가 있을 수 있어 개수 대신 순서와 소유를 확인한다.
                .andExpect(jsonPath("$.data.items[?(@.operationalReportId==%d)]".formatted(adminReportId)).isEmpty())
                .andExpect(jsonPath("$.data.items[0].operationalReportId").value(secondReportId))
                .andExpect(jsonPath("$.data.items[0].status").value("RECEIVED"))
                .andExpect(jsonPath("$.data.items[0].handledAt").isEmpty())
                .andExpect(jsonPath("$.data.items[1].operationalReportId").value(firstReportId))
                .andExpect(jsonPath("$.data.items[1].status").value("REVIEWING"))
                .andExpect(jsonPath("$.data.items[1].handledAt").isNotEmpty())
                .andExpect(jsonPath("$.data.items[1].type").value("BUG"))
                .andExpect(jsonPath("$.data.items[1].category").value("화면 오류"))
                .andExpect(jsonPath("$.data.items[1].content").value("첫 번째 리포트입니다."))
                // 처리한 관리자가 누구인지는 학생에게 내려주지 않는다.
                .andExpect(jsonPath("$.data.items[1].handledByNickname").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].submittedBy").doesNotExist());
    }

    @Test
    @DisplayName("관리자가 남긴 답변이 학생의 내 리포트와 관리자 목록에 보이고, 비우면 지워진다")
    void showsAdminReplyAndClearsIt() throws Exception {
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long reportId = createReport(studentSession, "답변을 기다리는 리포트입니다.");

        updateReply(adminSession, reportId, "  다음 배포에서 고치겠습니다.  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.adminReply").value("다음 배포에서 고치겠습니다."))
                .andExpect(jsonPath("$.data.repliedAt").isNotEmpty());

        mockMvc.perform(get("/api/me/operational-reports").session((MockHttpSession) studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].adminReply").value("다음 배포에서 고치겠습니다."))
                .andExpect(jsonPath("$.data.items[0].repliedAt").isNotEmpty())
                // 답변은 상태를 바꾸지 않는다.
                .andExpect(jsonPath("$.data.items[0].status").value("RECEIVED"));

        mockMvc.perform(get("/api/admin/operational-reports").session((MockHttpSession) adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[?(@.operationalReportId==%d)].adminReply".formatted(reportId))
                        .value("다음 배포에서 고치겠습니다."));

        updateReply(adminSession, reportId, "   ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.adminReply").isEmpty())
                .andExpect(jsonPath("$.data.repliedAt").isEmpty());
    }

    @Test
    @DisplayName("답변은 1000자를 넘을 수 없고, 학생은 답변을 남길 수 없다")
    void rejectsTooLongReplyAndStudentReply() throws Exception {
        HttpSession studentSession = login(mockMvc, "student@layerstudio.local", "password123");
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        long reportId = createReport(studentSession, "권한 확인용 리포트입니다.");

        updateReply(adminSession, reportId, "가".repeat(1001))
                .andExpect(status().isBadRequest());

        updateReply(studentSession, reportId, "학생이 쓴 답변")
                .andExpect(status().isForbidden());

        updateReply(adminSession, 999_999L, "없는 리포트")
                .andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions updateReply(
            HttpSession session,
            long reportId,
            String reply
    ) throws Exception {
        return mockMvc.perform(patch("/api/admin/operational-reports/{id}/reply", reportId)
                .with(csrf())
                .session((MockHttpSession) session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reply\": \"%s\"}".formatted(reply)));
    }

    @Test
    @DisplayName("로그인하지 않으면 내 리포트 목록을 볼 수 없다")
    void rejectsAnonymousRequest() throws Exception {
        mockMvc.perform(get("/api/me/operational-reports"))
                .andExpect(status().isUnauthorized());
    }

    private long createReport(HttpSession session, String content) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/me/operational-reports")
                        .with(csrf())
                        .session((MockHttpSession) session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "BUG",
                                  "category": "화면 오류",
                                  "content": "%s"
                                }
                                """.formatted(content)))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"operationalReportId\":(\\d+).*", "$1"));
    }
}
