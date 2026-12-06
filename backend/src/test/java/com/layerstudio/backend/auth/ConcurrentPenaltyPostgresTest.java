package com.layerstudio.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.layerstudio.backend.support.EnabledIfDockerAvailable;
import com.layerstudio.backend.support.PostgresIdentitySequenceAligner;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 로비는 `/api/auth/me`와 `/api/me/dashboard`를 동시에 부른다. 둘 다 밀린 마감 페널티를 적용한다.
 * 행 잠금과 버전 충돌은 실제 Postgres와 실제 동시 요청에서만 드러나므로 H2·MockMvc로는 확인할 수 없다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "spring.sql.init.mode=always")
@Import(PostgresIdentitySequenceAligner.class)
@EnabledIfDockerAvailable
class ConcurrentPenaltyPostgresTest {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    @DisplayName("밀린 페널티가 있을 때 동시에 온 요청이 모두 성공하고 페널티는 한 번만 적용된다")
    void concurrentRequestsApplyPendingPenaltyOnceAndAllSucceed() throws Exception {
        String session = login();
        int syncRateBefore = syncRate();
        Long questTemplateId = jdbc.queryForObject("""
                insert into quest_templates(is_active, reward_exp, reward_point, created_at, updated_at,
                    created_by, category, difficulty, description, title)
                values (true, 30, 10, now(), now(), 1, 'DAILY', 'NORMAL', '설명', '마감이 지난 과제')
                returning id
                """, Long.class);
        jdbc.update("""
                insert into user_quests(assignment_count, sync_rate_penalty_applied, assigned_at, assigned_by,
                    created_at, updated_at, due_at, quest_template_id, user_id, status)
                values (1, false, now() - interval '3 day', 1, now(), now(), now() - interval '1 day', ?, 2, 'ASSIGNED')
                """, questTemplateId);

        List<CompletableFuture<HttpResponse<String>>> inFlight = IntStream.range(0, 12)
                .mapToObj(i -> client.sendAsync(
                        request(i % 2 == 0 ? "/api/auth/me" : "/api/me/dashboard", session).GET().build(),
                        HttpResponse.BodyHandlers.ofString()))
                .toList();
        List<HttpResponse<String>> responses = inFlight.stream().map(CompletableFuture::join).toList();

        assertThat(responses).extracting(HttpResponse::statusCode).containsOnly(200);
        assertThat(syncRate()).isEqualTo(syncRateBefore - 5);
    }

    private int syncRate() {
        return jdbc.queryForObject("select sync_rate from users where id = 2", Integer.class);
    }

    private String login() throws Exception {
        HttpResponse<String> response = client.send(request("/api/auth/login", null)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"student@layerstudio.local\",\"password\":\"password123\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);

        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("JSESSIONID="))
                .map(cookie -> cookie.substring("JSESSIONID=".length()).split(";", 2)[0])
                .findFirst().orElseThrow();
    }

    private HttpRequest.Builder request(String path, String session) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (session != null) {
            builder.header("Cookie", "JSESSIONID=" + session);
        }
        return builder;
    }
}
