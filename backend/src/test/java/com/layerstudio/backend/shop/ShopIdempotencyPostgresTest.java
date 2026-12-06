package com.layerstudio.backend.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.layerstudio.backend.point.domain.PointLedgerEntry;
import com.layerstudio.backend.point.domain.PointLedgerReason;
import com.layerstudio.backend.point.repository.PointLedgerRepository;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.shop.repository.ShopItemRepository;
import com.layerstudio.backend.support.EnabledIfDockerAvailable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.domain.UserRole;
import com.layerstudio.backend.user.domain.UserStatus;
import com.layerstudio.backend.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 각 API 요청의 커밋과 실제 PostgreSQL 사용자 행 락을 검증한다. */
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
class ShopIdempotencyPostgresTest {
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
    @Autowired private ShopItemRepository items;
    @Autowired private PointLedgerRepository ledger;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> itemIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long id : userIds) {
            jdbc.update("delete from point_ledger where user_id = ?", id);
            jdbc.update("delete from shop_purchase_records where user_id = ?", id);
            jdbc.update("delete from lobby_repair_records where user_id = ?", id);
            jdbc.update("delete from users where id = ?", id);
        }
        for (Long id : itemIds) {
            jdbc.update("delete from shop_items where id = ?", id);
        }
    }

    @Test
    void itemListConfirmsIdempotencySupportBeforeClientCanPurchase() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/shop/items")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("purchaseIdempotencySupported").asBoolean()).isTrue();
    }

    @Test
    void authenticationFailureAfterLostResponseDoesNotPreventReplayAfterLogin() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        String key = UUID.randomUUID().toString();
        MvcResult first = purchase(userId, itemId, key, null);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        MvcResult expired = mockMvc.perform(post("/api/shop/items/%d/purchase".formatted(itemId))
                .with(csrf()).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn();
        assertThat(expired.getResponse().getStatus()).isEqualTo(401);
        MvcResult restored = purchase(userId, itemId, key, null);
        assertThat(restored.getResponse().getStatus()).isEqualTo(200);
        assertThat(restored.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertSingleCharge(userId, 999);
    }

    @Test
    void twentyUsersWithTwentySequentialRetriesChargeOnlyOnceEach() throws Exception {
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        int purchases = 0;
        int purchaseRows = 0;
        int chargedPoints = 0;
        int mismatches = 0;
        int changedResponses = 0;
        for (int index = 0; index < 20; index++) {
            long userId = user(1000);
            String key = UUID.randomUUID().toString();
            JsonNode first = null;
            for (int retry = 0; retry < 20; retry++) {
                MvcResult result = purchase(userId, itemId, key, null);
                assertThat(result.getResponse().getStatus()).isEqualTo(200);
                JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
                if (first == null) {
                    first = data;
                }
                if (!data.equals(first)) {
                    changedResponses++;
                }
            }
            purchases += count("shop_purchase_records", userId);
            purchaseRows += countPurchaseLedger(userId);
            int balance = users.findById(userId).orElseThrow().getPoint();
            chargedPoints += 1000 - balance;
            if (ledger.sumDeltaByUserId(userId) != balance) {
                mismatches++;
            }
        }
        System.out.printf("SHOP_RETRY_METRICS users=20 requests=400 purchases=%d purchase_ledger_rows=%d charged_points=%d duplicate_purchases=%d changed_responses=%d mismatched_users=%d%n",
                purchases, purchaseRows, chargedPoints, purchases - 20, changedResponses, mismatches);
        assertThat(purchases).isEqualTo(20);
        assertThat(purchaseRows).isEqualTo(20);
        assertThat(chargedPoints).isEqualTo(20);
        assertThat(changedResponses).isZero();
        assertThat(mismatches).isZero();
    }

    @Test
    void twentyConcurrentRequestsWithSameKeyReturnSameResponseAndChargeOnce() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        String key = UUID.randomUUID().toString();
        List<MvcResult> results = concurrent(userId, itemId, java.util.Collections.nCopies(20, key));
        JsonNode first = objectMapper.readTree(results.get(0).getResponse().getContentAsString());
        for (MvcResult result : results) {
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            assertThat(objectMapper.readTree(result.getResponse().getContentAsString())).isEqualTo(first);
        }
        assertSingleCharge(userId, 999);
        System.out.println("SHOP_CONCURRENT_RETRY_METRICS requests=20 purchases=1 purchase_ledger_rows=1 charged_points=1 mismatched_users=0");
    }

    @Test
    void distinctConcurrentKeysRemainDistinctPurchases() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        List<String> keys = java.util.stream.IntStream.range(0, 20)
                .mapToObj(index -> UUID.randomUUID().toString()).toList();
        for (MvcResult result : concurrent(userId, itemId, keys)) {
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
        }
        assertThat(count("shop_purchase_records", userId)).isEqualTo(20);
        assertThat(countPurchaseLedger(userId)).isEqualTo(20);
        assertThat(users.findById(userId).orElseThrow().getPoint()).isEqualTo(980);
        assertThat(ledger.sumDeltaByUserId(userId)).isEqualTo(980);
    }

    @Test
    void replaySurvivesChangedItemAndLaterPurchasesButRejectsChangedPayload() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.SINGLE_REPAIR, 5, null);
        String key = UUID.randomUUID().toString();
        MvcResult first = purchase(userId, itemId, key, "LAMP");
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(purchase(userId, itemId, UUID.randomUUID().toString(), "STATUE").getResponse().getStatus()).isEqualTo(200);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            ShopItem existing = items.findById(itemId).orElseThrow();
            existing.applyAdminEditableFields("changed", "changed", null, 9000, false);
        });
        MvcResult replay = purchase(userId, itemId, key, "LAMP");
        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(replay.getResponse().getContentAsString()))
                .isEqualTo(objectMapper.readTree(first.getResponse().getContentAsString()));
        assertConflict(purchase(userId, itemId, key, "STATUE"));
        assertConflict(purchase(userId, item(ShopItemEffectType.HP_POTION, 1, 1), key, null));
        assertThat(count("shop_purchase_records", userId)).isEqualTo(2);
        assertThat(countPurchaseLedger(userId)).isEqualTo(2);
        assertThat(users.findById(userId).orElseThrow().getPoint()).isEqualTo(990);
    }

    @Test
    void keysAreScopedToUserAndFailedPurchaseDoesNotReserveKey() throws Exception {
        long firstUser = user(1000);
        long secondUser = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        String key = UUID.randomUUID().toString();
        assertThat(purchase(firstUser, itemId, key, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(purchase(secondUser, itemId, key, null).getResponse().getStatus()).isEqualTo(200);
        assertSingleCharge(firstUser, 999);
        assertSingleCharge(secondUser, 999);
        long expensive = item(ShopItemEffectType.HP_POTION, 5000, 1);
        String failedKey = UUID.randomUUID().toString();
        assertThat(purchase(firstUser, expensive, failedKey, null).getResponse().getStatus()).isEqualTo(409);
        assertThat(purchase(firstUser, itemId, failedKey, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(count("shop_purchase_records", firstUser)).isEqualTo(2);
    }

    @Test
    void invalidKeysAreRejectedAndLegacyMissingKeysRemainCompatible() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        for (String key : List.of("", "with space", "a".repeat(129))) {
            MvcResult result = purchase(userId, itemId, key, null);
            assertThat(result.getResponse().getStatus()).isEqualTo(400);
            assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("code").asText())
                    .isEqualTo("IDEMPOTENCY_KEY_INVALID");
        }
        assertThat(count("shop_purchase_records", userId)).isZero();
        assertThat(purchase(userId, itemId, null, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(purchase(userId, itemId, null, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(count("shop_purchase_records", userId)).isEqualTo(2);
    }

    @Test
    void freeFullRepairReplaysTheExactOrderedResponseWithoutNewEffects() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.FULL_REPAIR, 0, null);
        String key = UUID.randomUUID().toString();
        MvcResult first = purchase(userId, itemId, key, null);
        MvcResult replay = purchase(userId, itemId, key, null);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        assertThat(replay.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertThat(count("shop_purchase_records", userId)).isEqualTo(1);
        assertThat(countPurchaseLedger(userId)).isZero();
        assertThat(count("lobby_repair_records", userId)).isEqualTo(6);
        assertThat(users.findById(userId).orElseThrow().getPoint()).isEqualTo(1000);
    }

    @Test
    void databaseRejectsDuplicateUserKeyEvenOutsideTheService() throws Exception {
        long userId = user(1000);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        String key = UUID.randomUUID().toString();
        assertThat(purchase(userId, itemId, key, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(purchase(userId, itemId, UUID.randomUUID().toString(), null).getResponse().getStatus()).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "update shop_purchase_records set idempotency_key = ? where id = "
                        + "(select max(id) from shop_purchase_records where user_id = ?)", key, userId))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(count("shop_purchase_records", userId)).isEqualTo(2);
        assertThat(countPurchaseLedger(userId)).isEqualTo(2);
    }

    @Test
    void concurrentPurchasesWithDifferentKeysNeverSpendMoreThanTheBalance() throws Exception {
        // 멱등 키가 모두 달라 재시도로 묶이지 않는 20개 요청이 잔액 3을 두고 경쟁한다.
        // 사용자 행 락이 없으면 여러 요청이 같은 잔액을 읽고 모두 통과해 잔액이 음수가 된다.
        long userId = user(3);
        long itemId = item(ShopItemEffectType.HP_POTION, 1, 1);
        List<String> keys = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            keys.add(UUID.randomUUID().toString());
        }

        List<MvcResult> results = concurrent(userId, itemId, keys);

        long succeeded = results.stream().filter(result -> result.getResponse().getStatus() == 200).count();
        assertThat(succeeded).isEqualTo(3);
        for (MvcResult result : results) {
            if (result.getResponse().getStatus() == 200) {
                continue;
            }
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("code").asText())
                    .isEqualTo("INSUFFICIENT_POINT");
        }
        assertThat(count("shop_purchase_records", userId)).isEqualTo(3);
        assertThat(countPurchaseLedger(userId)).isEqualTo(3);
        assertThat(users.findById(userId).orElseThrow().getPoint()).isZero();
        assertThat(ledger.sumDeltaByUserId(userId)).isZero();
    }

    private List<MvcResult> concurrent(long userId, long itemId, List<String> keys) throws Exception {
        CountDownLatch ready = new CountDownLatch(keys.size());
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(keys.size())) {
            var futures = keys.stream().map(key -> executor.submit(() -> {
                ready.countDown();
                if (!start.await(15, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent purchase start timed out");
                }
                return purchase(userId, itemId, key, null);
            })).toList();
            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
        }
    }

    private MvcResult purchase(long userId, long itemId, String key, String target) throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("AUTHENTICATED_USER_ID", userId);
        var request = post("/api/shop/items/%d/purchase".formatted(itemId)).with(csrf()).session(session)
                .contentType(MediaType.APPLICATION_JSON).content(target == null ? "{}" : "{\"target\":\"%s\"}".formatted(target));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request).andReturn();
    }

    private long user(int point) {
        String suffix = UUID.randomUUID().toString();
        Long id = new TransactionTemplate(transactionManager).execute(status -> {
            User user = users.save(new User(suffix + "@example.com", "unused-test-password", suffix, suffix,
                    null, UserRole.STUDENT, UserStatus.APPROVED, 10, 0, point));
            ledger.save(new PointLedgerEntry(user, point, PointLedgerReason.OPENING_BALANCE,
                    null, null, LocalDateTime.now()));
            return user.getId();
        });
        userIds.add(id);
        return id;
    }

    private long item(ShopItemEffectType type, int price, Integer effect) {
        Long id = items.save(new ShopItem("TEST_" + UUID.randomUUID(), "test item", "test", null,
                price, type, effect, true)).getId();
        itemIds.add(id);
        return id;
    }

    private int count(String table, long userId) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId);
    }

    private int countPurchaseLedger(long userId) {
        return jdbc.queryForObject("select count(*) from point_ledger where user_id = ? and reason = 'SHOP_PURCHASE'", Integer.class, userId);
    }

    private void assertSingleCharge(long userId, int balance) {
        assertThat(count("shop_purchase_records", userId)).isEqualTo(1);
        assertThat(countPurchaseLedger(userId)).isEqualTo(1);
        assertThat(users.findById(userId).orElseThrow().getPoint()).isEqualTo(balance);
        assertThat(ledger.sumDeltaByUserId(userId)).isEqualTo(balance);
    }

    private void assertConflict(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("code").asText())
                .isEqualTo("IDEMPOTENCY_KEY_CONFLICT");
    }
}
