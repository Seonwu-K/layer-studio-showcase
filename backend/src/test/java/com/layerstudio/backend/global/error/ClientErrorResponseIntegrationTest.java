package com.layerstudio.backend.global.error;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ClientErrorResponseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("없는 경로는 500이 아니라 404와 공통 error envelope를 반환한다")
    void unknownPathReturnsNotFound() throws Exception {
        mockMvc.perform(get("/robots.txt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드는 500이 아니라 405를 반환한다")
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        mockMvc.perform(delete("/api/health"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("지원하지 않는 Content-Type은 500이 아니라 415를 반환한다")
    void unsupportedMediaTypeReturnsUnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    @DisplayName("숫자 자리에 문자가 온 경로 변수는 500이 아니라 400을 반환한다")
    void nonNumericPathVariableReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/archives/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Invalid parameter: archiveId"));
    }

    @Test
    @DisplayName("필수 쿼리 파라미터가 없으면 500이 아니라 400을 반환한다")
    void missingRequiredQueryParameterReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/character-dialogues"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("enum에 없는 쿼리 값은 500이 아니라 400을 반환하고 입력 값을 그대로 돌려주지 않는다")
    void unknownEnumQueryValueReturnsBadRequestWithoutEchoingTheValue() throws Exception {
        MockHttpSession studentSession =
                (MockHttpSession) login(mockMvc, "student@layerstudio.local", "password123");

        mockMvc.perform(get("/api/me/user-quests").param("status", "<script>NOT_A_STATUS").session(studentSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Invalid parameter: status"));
    }

    @Test
    @DisplayName("모르는 정렬 방향은 500이 아니라 400을 반환하고, 대소문자는 가리지 않는다")
    void unknownSortDirectionReturnsBadRequest() throws Exception {
        MockHttpSession studentSession =
                (MockHttpSession) login(mockMvc, "student@layerstudio.local", "password123");

        mockMvc.perform(get("/api/me/user-quests").param("sortDirection", "sideways").session(studentSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(get("/api/me/user-quests").param("sortDirection", "desc").session(studentSession))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("파일 파트 없이 업로드하면 500이 아니라 400을 반환한다")
    void missingMultipartPartReturnsBadRequest() throws Exception {
        MockHttpSession studentSession =
                (MockHttpSession) login(mockMvc, "student@layerstudio.local", "password123");

        mockMvc.perform(multipart("/api/files/images").with(csrf()).session(studentSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
}
