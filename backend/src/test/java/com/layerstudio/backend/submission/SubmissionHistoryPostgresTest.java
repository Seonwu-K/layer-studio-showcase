package com.layerstudio.backend.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.feedback.domain.Feedback;
import com.layerstudio.backend.quest.domain.QuestDifficulty;
import com.layerstudio.backend.quest.domain.QuestTemplate;
import com.layerstudio.backend.submission.domain.Submission;
import com.layerstudio.backend.submission.domain.ReviewDecision;
import com.layerstudio.backend.support.EnabledIfDockerAvailable;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.userquest.domain.UserQuest;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfDockerAvailable
@TestPropertySource(properties = {
        "spring.sql.init.mode=never",
        "spring.jpa.defer-datasource-initialization=false",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class SubmissionHistoryPostgresTest {
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private EntityManager em;

    @ParameterizedTest
    @ValueSource(ints = {3, 5, 10})
    void historyHasConstantSqlAndPreservesFeedbackAndImageOrder(int rounds) throws Exception {
        User student = user(UserRole.STUDENT);
        User admin = user(UserRole.ADMIN);
        UserQuest quest = quest(student, admin);
        // 제출→보완 요청을 회차 순서대로 실제 상태 전이로 만든 뒤, 저장만 역순으로 한다.
        // 응답은 저장 순서와 무관하게 회차 오름차순이어야 한다.
        List<Submission> submissions = new ArrayList<>();
        for (int round = 1; round <= rounds; round++) {
            LocalDateTime submittedAt = LocalDateTime.of(2026, 9, round, 12, 0);
            Submission submission = Submission.submit(quest, student, "round " + round, List.of(), round, submittedAt);
            if (round < rounds) {
                submission.review(ReviewDecision.REWORK_REQUESTED, null, submittedAt.plusHours(1));
            }
            submissions.add(submission);
        }
        for (int round = rounds; round >= 1; round--) {
            Submission submission = submissions.get(round - 1);
            em.persist(submission);
            if (round < rounds) {
                Feedback feedback = new Feedback(submission, admin, "feedback " + round);
                if (round % 2 == 1) {
                    feedback.replaceImages(List.of("https://example.com/first.webp", "https://example.com/second.webp"));
                }
                em.persist(feedback);
            }
        }
        long studentId = student.getId();
        long questId = quest.getId();
        resetStatistics();
        JsonNode items = history(questId, studentId).get("data").get("items");
        assertThat(items.size()).isEqualTo(rounds);
        for (int index = 0; index < rounds; index++) {
            JsonNode item = items.get(index);
            assertThat(item.get("submissionRound").asInt()).isEqualTo(index + 1);
            assertThat(item.get("isActive").asBoolean()).isEqualTo(index == rounds - 1);
            if (index == rounds - 1) {
                assertThat(item.get("feedback").isNull()).isTrue();
                assertThat(item.get("status").asText()).isEqualTo("PENDING");
                continue;
            }
            assertThat(item.get("feedback").get("content").asText()).isEqualTo("feedback " + (index + 1));
            List<String> urls = mapper.convertValue(item.get("feedback").get("imageUrls"),
                    new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            List<String> expectedUrls = List.of();
            if (index % 2 == 0) {
                expectedUrls = List.of("https://example.com/first.webp", "https://example.com/second.webp");
            }
            assertThat(urls).isEqualTo(expectedUrls);
        }
        assertThat(statistics().getPrepareStatementCount()).isEqualTo(4);
    }

    @Test
    void emptyHistoryDoesNotIssueAnEmptyInQuery() throws Exception {
        User student = user(UserRole.STUDENT);
        UserQuest quest = quest(student, user(UserRole.ADMIN));
        long studentId = student.getId();
        long questId = quest.getId();
        resetStatistics();
        assertThat(history(questId, studentId).get("data").get("items").isEmpty()).isTrue();
        assertThat(statistics().getPrepareStatementCount()).isEqualTo(3);
    }

    @Test
    void otherStudentIsForbiddenAndMissingQuestIsNotFound() throws Exception {
        User owner = user(UserRole.STUDENT);
        User other = user(UserRole.STUDENT);
        UserQuest quest = quest(owner, user(UserRole.ADMIN));
        long questId = quest.getId();
        long otherId = other.getId();
        resetStatistics();
        mockMvc.perform(get("/api/me/user-quests/{id}/submissions", questId).session(session(otherId)))
                .andExpect(status().isForbidden());
        // Authentication + ownership lookup; no history or feedback query runs.
        assertThat(statistics().getPrepareStatementCount()).isEqualTo(2);
        mockMvc.perform(get("/api/me/user-quests/{id}/submissions", Long.MAX_VALUE).session(session(otherId)))
                .andExpect(status().isNotFound());
    }

    private JsonNode history(long questId, long userId) throws Exception {
        return mapper.readTree(mockMvc.perform(get("/api/me/user-quests/{id}/submissions", questId)
                        .session(session(userId))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private MockHttpSession session(long id) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("AUTHENTICATED_USER_ID", id);
        return session;
    }

    private User user(UserRole role) {
        String id = UUID.randomUUID().toString();
        User user = new User(id + "@example.com", "unused", id, id, null, role, UserStatus.APPROVED, 50, 0, 100);
        em.persist(user);
        return user;
    }

    private UserQuest quest(User student, User admin) {
        QuestTemplate template = new QuestTemplate("drawing", "drawing", true, QuestDifficulty.NORMAL,
                "DAILY", 30, 10, admin);
        em.persist(template);
        UserQuest quest = UserQuest.assign(student, template, admin, LocalDateTime.now(),
                LocalDateTime.of(2099, 1, 1, 0, 0), 1);
        em.persist(quest);
        return quest;
    }

    private Statistics statistics() {
        return em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    private void resetStatistics() {
        em.flush();
        em.clear();
        statistics().setStatisticsEnabled(true);
        statistics().clear();
    }
}
