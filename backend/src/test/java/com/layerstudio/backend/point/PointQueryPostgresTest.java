package com.layerstudio.backend.point;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.point.domain.PointLedgerEntry;
import com.layerstudio.backend.point.domain.PointLedgerReason;
import com.layerstudio.backend.support.AbstractMigratedPostgresIntegrationTest;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

class PointQueryPostgresTest extends AbstractMigratedPostgresIntegrationTest {
    @Autowired private EntityManager em;
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper mapper;

    @Test
    void monthlyTotalsUseOccurredAtHalfOpenBoundariesAndSeparateClawbacksAndOpeningBalances() throws Exception {
        User student = user(UserRole.STUDENT);
        entry(student, 70, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 9, 30, 23, 59, 59, 999999000));
        entry(student, 40, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 10, 1, 0, 0));
        entry(student, 20, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 10, 31, 23, 59, 59, 999999000));
        entry(student, 90, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 11, 1, 0, 0));
        LocalDateTime mid = LocalDateTime.of(2026, 10, 3, 12, 0);
        entry(student, -10, PointLedgerReason.REWARD_CLAWBACK, mid);
        entry(student, -15, PointLedgerReason.SHOP_PURCHASE, mid);
        entry(student, 200, PointLedgerReason.OPENING_BALANCE, mid);
        entry(student, -30, PointLedgerReason.ADJUSTMENT, mid);
        entry(user(UserRole.STUDENT), 1000, PointLedgerReason.QUEST_REWARD, mid);
        em.flush();
        mockMvc.perform(get("/api/me/points/summary").param("month", "2026-10").session(session(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.month").value("2026-10"))
                .andExpect(jsonPath("$.data.acquiredPoint").value(60))
                .andExpect(jsonPath("$.data.spentPoint").value(15))
                .andExpect(jsonPath("$.data.clawedBackPoint").value(10));
        mockMvc.perform(get("/api/me/points/summary").param("month", "2026-12").session(session(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.acquiredPoint").value(0))
                .andExpect(jsonPath("$.data.spentPoint").value(0))
                .andExpect(jsonPath("$.data.clawedBackPoint").value(0));
    }

    @Test
    void historyHasStableTieOrderPaginationAndNoOtherUsersEntriesOrLazyUserQueries() throws Exception {
        User student = user(UserRole.STUDENT);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(entry(student, 10+i, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 10, 1, 12, 0)));
        }
        entry(user(UserRole.STUDENT), 999, PointLedgerReason.QUEST_REWARD, LocalDateTime.of(2026, 10, 5, 12, 0));
        em.flush();
        em.clear();
        var statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        List<Long> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode data = mapper.readTree(mockMvc.perform(get("/api/me/points/history")
                            .param("page", String.valueOf(page)).param("size", "2").session(session(student)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("data");
            assertThat(data.get("totalElements").asLong()).isEqualTo(5);
            assertThat(data.get("totalPages").asInt()).isEqualTo(3);
            for (JsonNode item : data.get("items")) {
                seen.add(item.get("id").asLong());
                assertThat(item.get("reason").asText()).isEqualTo("QUEST_REWARD");
                assertThat(item.get("refId").isNull()).isTrue();
            }
            if (page == 0) {
                assertThat(statistics.getPrepareStatementCount()).isEqualTo(3); // auth + page + count
            }
        }
        assertThat(seen).containsExactly(ids.get(4), ids.get(3), ids.get(2), ids.get(1), ids.get(0));
        mockMvc.perform(get("/api/me/points/history").param("page", "99").session(session(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void emptyHistoryAndDefaultMonthUseSeoulEvenWithoutLedger() throws Exception {
        User admin = user(UserRole.ADMIN);
        em.flush();
        mockMvc.perform(get("/api/me/points/summary").session(session(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.month")
                        .value(YearMonth.now(ZoneId.of("Asia/Seoul")).toString()));
        mockMvc.perform(get("/api/me/points/history").session(session(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13", "2026-1", "0000-01", "2026-10-01", "", "junk"})
    void invalidMonthIs400(String month) throws Exception {
        User student = user(UserRole.STUDENT);
        em.flush();
        mockMvc.perform(get("/api/me/points/summary").param("month", month).session(session(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101"})
    void invalidPaginationIs400(String parameter) throws Exception {
        User student = user(UserRole.STUDENT);
        em.flush();
        String[] parts = parameter.split("=");
        mockMvc.perform(get("/api/me/points/history").param(parts[0], parts[1]).session(session(student)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anonymousAndInactiveStudentCannotAccessPointData() throws Exception {
        User inactive = user(UserRole.STUDENT);
        em.flush();
        em.createQuery("update User u set u.status = :status where u.id = :id")
                .setParameter("status", UserStatus.PENDING).setParameter("id", inactive.getId()).executeUpdate();
        em.clear();
        for (String path : List.of("/api/me/points/summary", "/api/me/points/history")) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(path).session(session(inactive))).andExpect(status().isUnauthorized());
        }
    }

    private long entry(User user, int delta, PointLedgerReason reason, LocalDateTime occurredAt) {
        PointLedgerEntry entry = new PointLedgerEntry(user, delta, reason, null, null, occurredAt);
        em.persist(entry);
        return entry.getId();
    }

    private User user(UserRole role) {
        String id = UUID.randomUUID().toString();
        User user = new User(id+"@example.com", "unused", id, id, null, role, UserStatus.APPROVED, 100, 0, 0);
        em.persist(user);
        return user;
    }

    private MockHttpSession session(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("AUTHENTICATED_USER_ID", user.getId());
        return session;
    }
}
