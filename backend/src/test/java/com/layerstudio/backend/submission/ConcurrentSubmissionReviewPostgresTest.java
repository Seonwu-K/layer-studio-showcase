package com.layerstudio.backend.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.point.repository.PointLedgerRepository;
import com.layerstudio.backend.quest.domain.QuestDifficulty;
import com.layerstudio.backend.quest.domain.QuestTemplate;
import com.layerstudio.backend.quest.repository.QuestTemplateRepository;
import com.layerstudio.backend.support.EnabledIfDockerAvailable;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 제출과 검수가 동시에 들어와도 한 번만 반영되는지를, 요청마다 실제로 커밋되는 PostgreSQL 위에서 확인한다.
 * H2 통합 테스트는 테스트 트랜잭션 하나 안에서 순서대로 실행되므로 행 잠금 경쟁을 재현하지 못한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.sql.init.mode=never",
        "spring.jpa.defer-datasource-initialization=false",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@EnabledIfDockerAvailable
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConcurrentSubmissionReviewPostgresTest {

    private static final int REWARD_EXP = 30;
    private static final int REWARD_POINT = 10;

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
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository users;
    @Autowired private QuestTemplateRepository questTemplates;
    @Autowired private PointLedgerRepository ledger;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void concurrentApprovalsOfTheSameSubmissionGrantTheRewardOnce() throws Exception {
        long adminId = user(UserRole.ADMIN);
        long studentId = user(UserRole.STUDENT);
        long userQuestId = assign(adminId, studentId);
        long submissionId = submit(studentId, userQuestId).get("data").get("submissionId").asLong();

        // 관리자 여럿이 같은 제출의 승인 버튼을 동시에 누른 상황.
        List<Callable<MvcResult>> approvals = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            long reviewerId = index == 0 ? adminId : user(UserRole.ADMIN);
            approvals.add(() -> review(reviewerId, submissionId, "APPROVED"));
        }

        List<MvcResult> results = runTogether(approvals);

        assertThat(results.stream().filter(result -> result.getResponse().getStatus() == 200)).hasSize(1);
        for (MvcResult result : results) {
            if (result.getResponse().getStatus() == 200) {
                continue;
            }
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(code(result)).isEqualTo("SUBMISSION_REVIEW_NOT_ALLOWED");
        }
        User student = users.findById(studentId).orElseThrow();
        assertThat(student.getPoint()).isEqualTo(REWARD_POINT);
        assertThat(student.getExp()).isEqualTo(REWARD_EXP);
        assertThat(rewardLedgerRows(studentId)).isEqualTo(1);
        assertThat(ledger.sumDeltaByUserId(studentId)).isEqualTo(REWARD_POINT);
    }

    @Test
    void conflictingConcurrentDecisionsLeaveOneConsistentResult() throws Exception {
        long adminId = user(UserRole.ADMIN);
        long studentId = user(UserRole.STUDENT);
        long userQuestId = assign(adminId, studentId);
        long submissionId = submit(studentId, userQuestId).get("data").get("submissionId").asLong();
        long otherAdminId = user(UserRole.ADMIN);

        List<MvcResult> results = runTogether(List.of(
                () -> review(adminId, submissionId, "APPROVED"),
                () -> review(otherAdminId, submissionId, "REJECTED")));

        List<MvcResult> accepted = results.stream()
                .filter(result -> result.getResponse().getStatus() == 200).toList();
        assertThat(accepted).hasSize(1);
        String decided = objectMapper.readTree(accepted.get(0).getResponse().getContentAsString())
                .get("data").get("submissionStatus").asText();

        // 어느 쪽이 이겼든 제출 상태, 과제 상태, 포인트가 그 한 결정과 맞아야 한다.
        boolean approved = decided.equals("APPROVED");
        assertThat(jdbc.queryForObject("select status from submissions where id = ?", String.class, submissionId))
                .isEqualTo(decided);
        assertThat(jdbc.queryForObject("select status from user_quests where id = ?", String.class, userQuestId))
                .isEqualTo(decided);
        assertThat(users.findById(studentId).orElseThrow().getPoint()).isEqualTo(approved ? REWARD_POINT : 0);
        assertThat(rewardLedgerRows(studentId)).isEqualTo(approved ? 1 : 0);
    }

    @Test
    void concurrentSubmissionsToTheSameQuestCreateOneRound() throws Exception {
        long adminId = user(UserRole.ADMIN);
        long studentId = user(UserRole.STUDENT);
        long userQuestId = assign(adminId, studentId);

        // 제출 버튼 연타. 과제 행 락이 없으면 둘 다 "검수 대기 아님"을 읽고 회차가 두 개 생긴다.
        List<Callable<MvcResult>> submissions = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            submissions.add(() -> submitRequest(studentId, userQuestId));
        }

        List<MvcResult> results = runTogether(submissions);

        assertThat(results.stream().filter(result -> result.getResponse().getStatus() == 200)).hasSize(1);
        for (MvcResult result : results) {
            if (result.getResponse().getStatus() == 200) {
                continue;
            }
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(code(result)).isEqualTo("USER_QUEST_NOT_SUBMITTABLE");
        }
        assertThat(jdbc.queryForObject(
                "select count(*) from submissions where user_quest_id = ?", Integer.class, userQuestId)).isEqualTo(1);
    }

    private List<MvcResult> runTogether(List<Callable<MvcResult>> requests) throws Exception {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(requests.size())) {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (Callable<MvcResult> request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Concurrent request start timed out");
                    }
                    return request.call();
                }));
            }
            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
        }
    }

    private MvcResult review(long adminId, long submissionId, String decision) throws Exception {
        return mockMvc.perform(post("/api/admin/submissions/%d/review".formatted(submissionId))
                        .with(csrf()).session(session(adminId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"%s\"}".formatted(decision)))
                .andReturn();
    }

    private JsonNode submit(long studentId, long userQuestId) throws Exception {
        MvcResult result = submitRequest(studentId, userQuestId);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private MvcResult submitRequest(long studentId, long userQuestId) throws Exception {
        return mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf()).session(session(studentId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"제출\",\"imageUrls\":[\"/uploads/submission-1.png\"]}"))
                .andReturn();
    }

    private long assign(long adminId, long studentId) throws Exception {
        long templateId = questTemplates.save(new QuestTemplate(
                "drawing", "drawing", true, QuestDifficulty.NORMAL, "DAILY", REWARD_EXP, REWARD_POINT,
                users.findById(adminId).orElseThrow())).getId();
        MvcResult result = mockMvc.perform(post("/api/admin/user-quests")
                        .with(csrf()).session(session(adminId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":%d,\"questTemplateId\":%d,\"dueAt\":\"2099-06-01T23:59:59\"}"
                                .formatted(studentId, templateId)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data").get("userQuestId").asLong();
    }

    private long user(UserRole role) {
        String id = UUID.randomUUID().toString();
        return users.save(new User(id + "@example.com", "unused-test-password", id, id, null,
                role, UserStatus.APPROVED, 50, 0, 0)).getId();
    }

    private MockHttpSession session(long userId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("AUTHENTICATED_USER_ID", userId);
        return session;
    }

    private String code(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("code").asText();
    }

    private int rewardLedgerRows(long userId) {
        return jdbc.queryForObject(
                "select count(*) from point_ledger where user_id = ? and reason = 'QUEST_REWARD'",
                Integer.class, userId);
    }
}
