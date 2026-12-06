package com.layerstudio.backend.point;

import static com.layerstudio.backend.support.TestLogin.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.layerstudio.backend.point.domain.PointLedgerEntry;
import com.layerstudio.backend.point.domain.PointLedgerReason;
import com.layerstudio.backend.point.domain.PointLedgerRefType;
import com.layerstudio.backend.point.repository.PointLedgerRepository;
import com.layerstudio.backend.shop.domain.ShopItem;
import com.layerstudio.backend.shop.domain.ShopItemEffectType;
import com.layerstudio.backend.shop.repository.ShopItemRepository;
import com.layerstudio.backend.shop.repository.ShopPurchaseRecordRepository;
import com.layerstudio.backend.user.domain.User;
import com.layerstudio.backend.user.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import java.util.List;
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

/**
 * 포인트가 움직이는 세 경로(승인 보상, 재제출 회수, 상점 구매)가 모두 원장에 남고, 매 단계
 * `SUM(delta) = users.point`가 유지되는지 실제 API 흐름으로 확인한다 (#66 2단계).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PointLedgerFlowIntegrationTest {

    private static final String STUDENT_EMAIL = "student@layerstudio.local";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PointLedgerRepository pointLedgerRepository;

    @Autowired
    private ShopItemRepository shopItemRepository;

    @Autowired
    private ShopPurchaseRecordRepository shopPurchaseRecordRepository;

    @Test
    @DisplayName("승인 보상, 재제출 회수, 재승인, 상점 구매가 모두 원장에 남고 매 단계 합계가 잔액과 같다")
    void everyPointChangeIsRecordedInLedger() throws Exception {
        HttpSession adminSession = login(mockMvc, "operator@layerstudio.local", "password123");
        HttpSession studentSession = login(mockMvc, STUDENT_EMAIL, "password123");
        long userQuestId = assignUserQuest(adminSession, createQuestTemplate(adminSession));

        long firstSubmissionId = createSubmission(studentSession, userQuestId);
        approveSubmission(adminSession, firstSubmissionId);
        assertBalance(10);

        long secondSubmissionId = createSubmission(studentSession, userQuestId);
        assertBalance(0);

        approveSubmission(adminSession, secondSubmissionId);
        assertBalance(10);

        long itemId = createRepairItem(4);
        purchase(studentSession, itemId, "LAMP");
        assertBalance(6);

        long purchaseRecordId = shopPurchaseRecordRepository
                .findByUserIdOrderByCreatedAtDesc(student().getId()).get(0).getId();
        assertThat(studentLedger())
                .extracting(PointLedgerEntry::getDelta, PointLedgerEntry::getReason,
                        PointLedgerEntry::getRefType, PointLedgerEntry::getRefId)
                .containsExactly(
                        tuple(10, PointLedgerReason.QUEST_REWARD, PointLedgerRefType.SUBMISSION, firstSubmissionId),
                        // 회수는 새 제출이 아니라 보상을 받았던 제출을 참조한다
                        tuple(-10, PointLedgerReason.REWARD_CLAWBACK, PointLedgerRefType.SUBMISSION, firstSubmissionId),
                        tuple(10, PointLedgerReason.QUEST_REWARD, PointLedgerRefType.SUBMISSION, secondSubmissionId),
                        tuple(-4, PointLedgerReason.SHOP_PURCHASE, PointLedgerRefType.SHOP_PURCHASE_RECORD,
                                purchaseRecordId));
    }

    @Test
    @DisplayName("잔액이 부족해 거부된 구매는 원장에 아무것도 남기지 않는다")
    void rejectedPurchaseLeavesNoLedgerEntry() throws Exception {
        HttpSession studentSession = login(mockMvc, STUDENT_EMAIL, "password123");
        long itemId = createRepairItem(4);

        mockMvc.perform(post("/api/shop/items/%d/purchase".formatted(itemId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"target\": \"LAMP\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_POINT"));

        assertThat(studentLedger()).isEmpty();
        assertBalance(0);
    }

    private void assertBalance(int expected) {
        User student = student();
        assertThat(student.getPoint()).isEqualTo(expected);
        assertThat(pointLedgerRepository.sumDeltaByUserId(student.getId())).isEqualTo(expected);
    }

    private User student() {
        return userRepository.findByEmail(STUDENT_EMAIL).orElseThrow();
    }

    private List<PointLedgerEntry> studentLedger() {
        Long studentId = student().getId();
        return pointLedgerRepository.findAll().stream()
                .filter(entry -> entry.getUser().getId().equals(studentId))
                .sorted((left, right) -> left.getId().compareTo(right.getId()))
                .toList();
    }

    private long createRepairItem(int price) {
        return shopItemRepository.save(new ShopItem(
                "LEDGER_TEST_REPAIR", "수리 키트", "원장 테스트용", null, price,
                ShopItemEffectType.SINGLE_REPAIR, null, true)).getId();
    }

    private void purchase(HttpSession studentSession, long itemId, String target) throws Exception {
        mockMvc.perform(post("/api/shop/items/%d/purchase".formatted(itemId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"target\": \"%s\"}".formatted(target)))
                .andExpect(status().isOk());
    }

    private long createQuestTemplate(HttpSession adminSession) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/quest-templates")
                        .with(csrf())
                        .session((MockHttpSession) adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "원장 확인용 퀘스트",
                                  "description": "보상이 원장에 남는지 확인합니다.",
                                  "isActive": true,
                                  "difficulty": "NORMAL",
                                  "category": "DAILY",
                                  "tags": [],
                                  "imageUrls": [],
                                  "rewardExp": 30,
                                  "rewardPoint": 10
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        return extractId(result, "questTemplateId");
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

        return extractId(result, "userQuestId");
    }

    private long createSubmission(HttpSession studentSession, long userQuestId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/me/user-quests/%d/submissions".formatted(userQuestId))
                        .with(csrf())
                        .session((MockHttpSession) studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "제출합니다.",
                                  "imageUrls": ["/uploads/submission-1.png"]
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        return extractId(result, "submissionId");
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

    private long extractId(MvcResult result, String fieldName) throws Exception {
        String content = result.getResponse().getContentAsString();
        return Long.parseLong(content.replaceAll(".*\"" + fieldName + "\":(\\d+).*", "$1"));
    }
}
